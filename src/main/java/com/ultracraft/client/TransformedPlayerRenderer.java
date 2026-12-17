package com.ultracraft.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.ultracraft.Ultracraft;
import com.ultracraft.client.model.BbAnimation;
import com.ultracraft.client.model.BbModel;
import com.ultracraft.client.model.TransformationModels;
import com.ultracraft.client.model.TransformationVisuals;
import com.ultracraft.movement.V1Movement;
import com.ultracraft.weapon.Rocket;
import com.ultracraft.weapon.V1Weapons;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/** Remplace l'apparence du joueur par le modèle de sa transformation. */
@EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
public final class TransformedPlayerRenderer {
    /** Début du dernier coup de chaque joueur (en ticks de vie), pour jouer l'animation de coup en entier. */
    private static final Map<Integer, Integer> ATTACK_START = new HashMap<>();
    /** État de la course de chaque joueur (temps dans l'animation, poids du fondu). */
    private static final Map<Integer, RunState> RUN_STATE = new HashMap<>();
    /** Déplacement horizontal par tick (blocs) au-dessus duquel on considère que le joueur avance. */
    private static final float MOVING_THRESHOLD = 0.06F;
    /** À l'arrêt, temps maximal (secondes) pour finir le pas jusqu'à l'image proche de l'idle. */
    private static final float FINISH_SECONDS = 0.2F;
    /** Durée du fondu idle <-> course, en secondes. */
    private static final float BLEND_SECONDS = 0.15F;

    private static final class RunState {
        float runTime;
        float weight;
        float lastAge;
        /** À l'arrêt : temps de course à atteindre (l'image proche de l'idle) avant le fondu, ou NaN. */
        float stopTarget = Float.NaN;
        /** Vitesse (secondes d'animation par seconde) pour rejoindre stopTarget. */
        float stopRate;

        RunState(float phase, float age) {
            runTime = phase;
            lastAge = age;
        }

        /** Avance l'état et renvoie le poids de la course (0 = idle, 1 = course), lissé. */
        float update(boolean moving, boolean suppressed, float age, float phase, float length, float speed) {
            float dt = Mth.clamp(age - lastAge, 0F, 0.1F);
            lastAge = age;
            if (suppressed) {
                // Pendant un dash, wall jump ou glissade (qui recouvrent tout), la course s'efface : à la fin on revient
                // vers l'idle, puis la course repart de son image de départ. Revenir directement vers
                // une image de course quelconque ferait monter le bras pendant le fondu.
                stopTarget = Float.NaN;
                weight = Math.max(0F, weight - dt / BLEND_SECONDS);
                if (weight <= 0F) {
                    runTime = phase;
                }
            } else if (moving) {
                stopTarget = Float.NaN;
                if (weight < 1F) {
                    weight = Math.min(1F, weight + dt / BLEND_SECONDS); // fondu, course figée à l'image de départ
                } else {
                    runTime += dt * speed;
                }
            } else if (weight > 0F) {
                if (weight >= 1F && length > 0) {
                    if (Float.isNaN(stopTarget)) {
                        // image proche de l'idle la plus proche (en avant ou en arrière dans la boucle)
                        float forward = phase + (float) Math.ceil((runTime - phase) / length) * length;
                        float backward = forward - length;
                        stopTarget = forward - runTime <= runTime - backward ? forward : backward;
                        // durée fixe : l'arrêt prend toujours le même temps, quel que soit le moment du pas
                        stopRate = Math.abs(stopTarget - runTime) / FINISH_SECONDS;
                    }
                    float step = stopRate <= 0 ? Float.MAX_VALUE : dt * stopRate;
                    runTime += stopTarget >= runTime ? Math.min(step, stopTarget - runTime)
                            : -Math.min(step, runTime - stopTarget);
                    if (runTime == stopTarget) {
                        runTime = stopTarget;
                        weight = Math.max(0F, 1F - 0.0001F); // passe au fondu de sortie
                    }
                } else {
                    weight = Math.max(0F, weight - dt / BLEND_SECONDS);
                }
                if (weight <= 0F) {
                    runTime = phase;
                    stopTarget = Float.NaN;
                }
            }
            if (length > 0 && runTime > 1000F * length) {
                runTime = phase + (runTime - phase) % length; // évite de perdre en précision
            }
            float w = weight;
            return w * w * (3F - 2F * w);
        }
    }
    /** Couches d'animation jouées par-dessus idle/course pour chaque joueur (dash, wall jump, glissade murale). */
    private static final Map<Integer, Overlays> OVERLAYS = new HashMap<>();
    /** Sur une roquette, V1 est descendu de ça (blocs) sous le dessus de la roquette. */
    private static final float RIDE_DROP = 0.2F;
    /** Pendant la glissade, angle max (degrés) de la tête par rapport au corps. */
    private static final float SLIDE_HEAD_LIMIT = 75F;

    private static final class Overlays {
        /** Dash : fondus courts (le dash ne dure que 0.25s), dernière image gardée si on enchaîne. */
        final OneShotState dash = new OneShotState(0.05F, 0.1F, 0.15F, true);
        /** Wall jump : rejoué depuis le début à chaque saut. */
        final OneShotState wallJump = new OneShotState(0.05F, 0.05F, 0.2F, false);
        /** Coup (poing ou clic gauche) : rejoué à chaque coup, fondus très courts. */
        final OneShotState attack = new OneShotState(0.04F, 0F, 0.12F, false);
        /** Parry réussi : joué par-dessus le coup. */
        final OneShotState parry = new OneShotState(0.03F, 0F, 0.15F, false);
        final LoopState wallSlide = new LoopState(0.1F, 0.15F);
        /** Revolver en main : pose de visée tant qu'il est sorti. */
        final LoopState gun = new LoopState(0.12F, 0.12F);
        /** Glissade au sol : fondu rapide, la glissade démarre instantanément. */
        final LoopState slide = new LoopState(0.08F, 0.12F);
    }

    /** Animation jouée une fois à chaque déclenchement (dash, wall jump), avec fondus. */
    private static final class OneShotState {
        final float fadeIn;
        /** Après la fin de l'animation, temps pendant lequel la dernière image reste avant le fondu de sortie. */
        final float hold;
        final float fadeOut;
        /** Relancée avant la fin du fondu de sortie : garder la dernière image au lieu de rejouer l'animation. */
        final boolean holdWhenChained;

        int startTick = Integer.MIN_VALUE;
        float weight;
        float lastAge;
        boolean chained;
        float animTime;

        OneShotState(float fadeIn, float hold, float fadeOut, boolean holdWhenChained) {
            this.fadeIn = fadeIn;
            this.hold = hold;
            this.fadeOut = fadeOut;
            this.holdWhenChained = holdWhenChained;
        }

        /** Avance l'état et renvoie le poids de l'animation (0 = invisible, 1 = complète), lissé. */
        float update(Integer start, float ageTicks, float length) {
            float age = ageTicks / 20F;
            float dt = Mth.clamp(age - lastAge, 0F, 0.1F);
            lastAge = age;
            if (start != null && start != startTick) {
                chained = holdWhenChained && weight > 0F && startTick != Integer.MIN_VALUE;
                startTick = start;
            }
            float elapsed = start == null ? -1F : (ageTicks - start) / 20F;
            boolean active = elapsed >= 0F && elapsed <= length + hold;
            weight = active ? Math.min(1F, weight + dt / fadeIn) : Math.max(0F, weight - dt / fadeOut);
            if (weight <= 0F) {
                chained = false;
            }
            animTime = chained ? length : Mth.clamp(elapsed, 0F, length);
            float w = weight;
            return w * w * (3F - 2F * w);
        }
    }

    /** Animation en boucle tant qu'une condition est vraie (glissade murale), avec fondus. */
    private static final class LoopState {
        final float fadeIn;
        final float fadeOut;
        float weight;
        float lastAge;
        float animTime;

        LoopState(float fadeIn, float fadeOut) {
            this.fadeIn = fadeIn;
            this.fadeOut = fadeOut;
        }

        float update(boolean active, float ageTicks) {
            float age = ageTicks / 20F;
            float dt = Mth.clamp(age - lastAge, 0F, 0.1F);
            lastAge = age;
            weight = active ? Math.min(1F, weight + dt / fadeIn) : Math.max(0F, weight - dt / fadeOut);
            animTime = weight > 0F ? animTime + dt : 0F; // repart du début à chaque glissade
            float w = weight;
            return w * w * (3F - 2F * w);
        }
    }

    /** Image de départ de chaque animation de course (la plus proche de l'idle), calculée une fois. */
    private static final Map<BbAnimation, Float> RUN_PHASE = new java.util.IdentityHashMap<>();

    private TransformedPlayerRenderer() {
    }

    // ------------------------------------------------------------------ 3e personne / autres joueurs

    @SubscribeEvent
    static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        String id = ClientTransformationData.get(player.getId());
        if (id.isEmpty() || !(player instanceof AbstractClientPlayer clientPlayer)) {
            return;
        }
        BbModel model = TransformationModels.get(id);
        TransformationVisuals.Visual visual = TransformationVisuals.get(id);
        if (model == null || visual == null) {
            return; // pas de modèle : on garde le skin normal
        }
        event.setCanceled(true);
        if (player.isInvisible()) {
            return;
        }

        float partialTick = event.getPartialTick();
        PoseStack poseStack = event.getPoseStack();

        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot);
        float netHeadYaw = Mth.wrapDegrees(headYaw - bodyYaw);
        float headPitch = Mth.lerp(partialTick, player.xRotO, player.getXRot());

        // Monté sur une roquette : V1 suit son orientation (sur le dos si elle l'est) et le regard
        // est mesuré par rapport à elle
        Rocket rocket = player.getVehicle() instanceof Rocket r ? r : null;
        Quaternionf rideOrientation = rocket == null ? null : rocket.renderOrientation(partialTick);
        if (rideOrientation != null) {
            Vec3 look = player.getViewVector(partialTick);
            Vector3f local = new Quaternionf(rideOrientation).conjugate()
                    .transform(new Vector3f((float) look.x, (float) look.y, (float) look.z));
            netHeadYaw = (float) Math.toDegrees(Math.atan2(-local.x, local.z));
            headPitch = (float) -Math.toDegrees(Math.asin(Mth.clamp(local.y, -1F, 1F)));
        }

        float limbSpeed = Math.min(1F, player.walkAnimation.speed(partialTick));
        float ageTicks = player.tickCount + partialTick;
        float ageSeconds = ageTicks / 20F;

        model.resetPose();

        // Repos : joué aussi pendant la marche. Si une animation de course existe,
        // on passe progressivement de idle à course selon la vitesse.
        BbAnimation idle = visual.idle(model);
        BbAnimation run = visual.run(model);
        // Couches par-dessus idle/course, mélangées avec fondus, de la plus basse à la plus haute :
        // glissade murale, glissade au sol, wall jump, dash. La tête n'y est jamais animée : elle suit le regard.
        Overlays overlays = OVERLAYS.computeIfAbsent(player.getId(), k -> new Overlays());
        List<Map<BbModel.Bone, float[]>> overlayPoses = new ArrayList<>();
        float[] overlayWeights = new float[7];
        float overlayTotal = 0F;

        BbAnimation wallSlide = visual.wallSlide(model);
        Map<BbModel.Bone, float[]> wallSlidePose = new HashMap<>();
        if (wallSlide != null) {
            overlayWeights[0] = overlays.wallSlide.update(V1MovementClient.isWallSliding(player), ageTicks);
            if (overlayWeights[0] > 0F) {
                wallSlide.pose(model, overlays.wallSlide.animTime, visual.headBone(), wallSlidePose);
            }
        }
        overlayPoses.add(wallSlidePose);

        BbAnimation slide = visual.slide(model);
        Map<BbModel.Bone, float[]> slidePose = new HashMap<>();
        if (slide != null) {
            overlayWeights[1] = overlays.slide.update(V1MovementClient.isSliding(player), ageTicks);
            if (overlayWeights[1] > 0F) {
                slide.pose(model, overlays.slide.animTime, visual.headBone(), slidePose);
            }
        }
        overlayPoses.add(slidePose);

        BbAnimation wallJump = visual.wallJump(model);
        Map<BbModel.Bone, float[]> wallJumpPose = new HashMap<>();
        if (wallJump != null) {
            overlayWeights[2] = overlays.wallJump.update(V1MovementClient.wallJumpStartTick(player), ageTicks, wallJump.length());
            if (overlayWeights[2] > 0F) {
                wallJump.pose(model, overlays.wallJump.animTime, visual.headBone(), wallJumpPose);
            }
        }
        overlayPoses.add(wallJumpPose);

        BbAnimation dash = visual.dash(model);
        Map<BbModel.Bone, float[]> dashPose = new HashMap<>();
        if (dash != null) {
            overlayWeights[3] = overlays.dash.update(V1MovementClient.dashStartTick(player), ageTicks, dash.length());
            if (overlayWeights[3] > 0F) {
                dash.pose(model, overlays.dash.animTime, visual.headBone(), dashPose);
            }
        }
        overlayPoses.add(dashPose);

        // Revolver en main : 1re image de son animation, animation entière à chaque tir
        // arme sortie (revolver ou lance-roquette) : même pose de visée pour l'instant
        boolean gunOut = WeaponClient.weaponOf(player) != V1Weapons.NONE;
        BbAnimation gun = visual.revolver(model);
        Map<BbModel.Bone, float[]> gunPose = new HashMap<>();
        if (gun != null) {
            overlayWeights[4] = overlays.gun.update(gunOut, ageTicks);
            if (overlayWeights[4] > 0F) {
                gunPose(model, visual, gun, player, ageTicks, 1F, gunPose);
            }
        }
        overlayPoses.add(gunPose);

        // Coup (poing ou clic gauche) ou lancer de pièce : tout en haut, joué à la vitesse réglée
        Strike strike = strike(model, visual, player);
        Map<BbModel.Bone, float[]> attackPose = new HashMap<>();
        if (strike != null) {
            overlayWeights[5] = overlays.attack.update(strike.start(), ageTicks, strike.anim().length() / strike.speed());
            if (overlayWeights[5] > 0F) {
                strike.anim().pose(model, overlays.attack.animTime * strike.speed(), visual.headBone(), attackPose);
            }
        }
        overlayPoses.add(attackPose);

        // Parry réussi : par-dessus le coup
        BbAnimation parry = visual.parry(model);
        Map<BbModel.Bone, float[]> parryPose = new HashMap<>();
        if (parry != null) {
            overlayWeights[6] = overlays.parry.update(ParryEffects.parryStartTick(player), ageTicks, parry.length());
            if (overlayWeights[6] > 0F) {
                parry.pose(model, overlays.parry.animTime, visual.headBone(), parryPose);
            }
        }
        overlayPoses.add(parryPose);

        // Pendant la glissade, le corps reste tourné dans le sens de la glissade : bouger la caméra
        // ne tourne que la tête (dans une limite), comme si V1 regardait autour de lui.
        Float slideYaw = V1MovementClient.slideYaw(player);
        if (slideYaw != null && overlays.slide.weight > 0F) {
            float w = overlays.slide.weight;
            bodyYaw += Mth.wrapDegrees(slideYaw - bodyYaw) * w * w * (3F - 2F * w);
            netHeadYaw = Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -SLIDE_HEAD_LIMIT, SLIDE_HEAD_LIMIT);
        }

        for (float w : overlayWeights) {
            overlayTotal += w;
        }
        // Arme en main : le bras qui la tient garde la pose de l'arme pendant les coups
        if (gunOut) {
            model.removeFromPose(visual.leftArmBone(), attackPose);
            model.removeFromPose(visual.leftArmBone(), parryPose);
        }
        // Pendant un mouvement (dash, glissade...), seul le bras qui tient l'arme garde la pose de l'arme
        float movementWeight = overlayWeights[0] + overlayWeights[1] + overlayWeights[2] + overlayWeights[3];
        if (movementWeight > 0F) {
            model.retainOnly(visual.leftArmBone(), gunPose);
        }
        // Glissade au sol : le bras de l'arme reprend la pose de la glissade (le long du corps),
        // mais continue de suivre le regard
        BbAnimation ride = rocket == null ? null : visual.ride(model);
        // sur la roquette, le bras de l'arme suit toujours la caméra (même sans arme sortie)
        float gunLookWeight = ride != null ? 1F : overlayWeights[4];
        overlayWeights[4] *= 1F - overlayWeights[1];

        if (ride != null) {
            // Sur la roquette : pose de ride, seul le bras qui tient l'arme garde la pose (et l'anim) de l'arme
            Map<BbModel.Bone, float[]> ridePose = new HashMap<>();
            ride.pose(model, ageSeconds, null, ridePose); // la tête garde la pose de ride
            model.retainOnly(visual.leftArmBone(), gunPose);
            model.blendPoses(ridePose, ridePose, 0F, overlayPoses, overlayWeights);
        } else if (run != null || overlayTotal > 0F) {
            // Fondu idle -> course par quaternions. La tête n'est pas animée par la course : elle suit le regard.
            Map<BbModel.Bone, float[]> idlePose = new HashMap<>();
            Map<BbModel.Bone, float[]> runPose = new HashMap<>();
            if (idle != null) {
                idle.pose(model, ageSeconds * visual.idleSpeed(), null, idlePose);
            }
            if (run == null) {
                model.blendPoses(idlePose, idlePose, 0F, overlayPoses, overlayWeights);
            } else {
                // Les fondus idle <-> course se font toujours à l'image de la course la plus proche
                // de l'idle : au départ la course part de là, et à l'arrêt elle finit son pas
                // jusque-là avant de revenir à l'idle. Ailleurs, certaines poses sont trop loin
                // de l'idle et les bras feraient un grand arc (vers le haut) pendant le fondu.
                float phase = RUN_PHASE.computeIfAbsent(run,
                        r -> r.closestTimeTo(model, idle, 0F, visual.headBone()));
                RunState state = RUN_STATE.computeIfAbsent(player.getId(), k -> new RunState(phase, ageSeconds));
                // Vrai déplacement horizontal du dernier tick (réagit plus vite et plus régulièrement
                // que la vitesse d'animation vanilla, qui diminue lentement après l'arrêt)
                double moved = Math.sqrt(Mth.square(player.getX() - player.xo) + Mth.square(player.getZ() - player.zo));
                // Le coup ne coupe pas la course : il se joue sur le haut du corps pendant que les jambes courent
                float w = state.update(moved > MOVING_THRESHOLD, movementWeight > 0F,
                        ageSeconds, phase, run.length(), visual.runSpeed());
                run.pose(model, state.runTime, visual.headBone(), runPose);
                if (w > 0F) {
                    // en courant, l'arme ne garde que le bras qui la tient : jambes et autre bras courent
                    model.retainOnly(visual.leftArmBone(), gunPose);
                    for (Map<BbModel.Bone, float[]> pose : List.of(attackPose, parryPose)) {
                        model.removeFromPose(visual.rightLegBone(), pose);
                        model.removeFromPose(visual.leftLegBone(), pose);
                        // le coup se donne avec le bras droit du modèle : l'autre bras continue de courir
                        model.removeFromPose(visual.leftArmBone(), pose);
                    }
                }
                BbModel.Bone headBone = visual.headBone() == null ? null : model.bone(visual.headBone());
                if (headBone != null && idlePose.containsKey(headBone)) {
                    runPose.put(headBone, idlePose.get(headBone)); // la tête garde l'idle
                }
                model.blendPoses(idlePose, runPose, w, overlayPoses, overlayWeights);
            }
        } else if (idle != null) {
            idle.apply(model, ageSeconds * visual.idleSpeed(), 1F);
        }

        // La tête suit le regard (sauf sur la roquette) ; certains os enfants (le cou) restent fixes
        BbModel.Bone head = visual.headBone() == null || ride != null ? null : model.bone(visual.headBone());
        if (head != null) {
            // en miroir, tourner la tête d'un côté demande la rotation inverse
            head.setLook(headPitch, visual.mirrored() ? netHeadYaw : -netHeadYaw, visual.headPivot());
            for (String name : visual.fixedUnderHead()) {
                BbModel.Bone bone = model.bone(name);
                if (bone != null) {
                    bone.setIgnoreParentLook(true);
                }
            }
        }

        // Revolver en main : le bras qui le tient suit le regard (haut/bas et côtés), comme la tête
        BbModel.Bone gunArm = visual.leftArmBone() == null ? null : model.bone(visual.leftArmBone());
        if (gunArm != null && gunLookWeight > 0F && visual.leftShoulder() != null) {
            float gw = gunLookWeight;
            gunArm.setLook(headPitch * gw, (visual.mirrored() ? netHeadYaw : -netHeadYaw) * gw, visual.leftShoulder());
        }

        poseStack.pushPose();
        if (rideOrientation != null) {
            // autour du centre de la roquette, pieds sur son dessus
            Vec3 offset = rocket.getPosition(partialTick).subtract(player.getPosition(partialTick));
            float half = rocket.getBbHeight() / 2F;
            poseStack.translate(offset.x, offset.y + half, offset.z);
            poseStack.mulPose(rideOrientation); // le modèle Blockbench regarde vers +Z, comme la roquette
            poseStack.translate(0F, half - RIDE_DROP, 0F);
        } else {
            poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw)); // le modèle Blockbench regarde vers +Z
        }
        float scale = visual.scale() / 16F;
        poseStack.scale(scale, scale, scale);
        if (visual.mirrored()) {
            poseStack.scale(-1F, 1F, 1F); // gauche et droite inversées
        }
        showWeapon(model, visual, player);
        WeaponRenderer.attachToHand(model, player);
        model.render(poseStack, event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(model.texture())),
                event.getPackedLight(), LivingEntityRenderer.getOverlayCoords(player, 0F));
        WeaponRenderer.renderAtHand(player, event.getMultiBufferSource(), event.getPackedLight(),
                LivingEntityRenderer.getOverlayCoords(player, 0F), false);
        poseStack.popPose();
    }

    /** Mouvement du bras libre à jouer : animation, tick de début et vitesse. */
    private record Strike(BbAnimation anim, Integer start, float speed) {
    }

    /** Vitesse de l'animation du lancer de pièce (1 = vitesse du fichier). */
    private static final float COIN_THROW_SPEED = 1.5F;
    /** En 1re personne, le bras qui lance la pièce est remonté de ça (pixels du modèle). */
    private static final float FIRST_PERSON_COIN_UP = 2.5F;

    /** Le plus récent entre le coup de poing et le lancer de pièce (le pouce), ou null. */
    private static Strike strike(BbModel model, TransformationVisuals.Visual visual, Player player) {
        BbAnimation attack = visual.attack(model);
        Integer attackStart = attackStartTick(player);
        BbAnimation coin = visual.coinThrow(model);
        Integer coinStart = WeaponClient.coinStartTick(player);
        if (coinStart != null && coinStart > player.tickCount) {
            coinStart = null; // lancer d'avant une mort ou un changement de monde : il cachait le coup de poing
        }
        if (coin != null && coinStart != null && (attack == null || attackStart == null || coinStart >= attackStart)) {
            return new Strike(coin, coinStart, COIN_THROW_SPEED);
        }
        return attack == null ? null : new Strike(attack, attackStart, visual.attackSpeed());
    }

    /** Secondes depuis le début du dernier coup, ou -1 si aucun. */
    /** Tick du début du dernier coup (bras qui part : coup de poing ou clic gauche), ou null. */
    private static Integer attackStartTick(Player player) {
        if (player.swinging) {
            int start = player.tickCount - Math.max(player.swingTime, 0);
            Integer known = ATTACK_START.get(player.getId());
            if (known == null || start > known + 1) {
                ATTACK_START.put(player.getId(), start);
            }
        }
        Integer start = ATTACK_START.get(player.getId());
        if (start != null && start > player.tickCount) {
            ATTACK_START.remove(player.getId());
            return null;
        }
        return start;
    }

    /** Amplitude du tremblement du bras pendant la charge du laser (degrés, charge pleine). */
    private static final float CHARGE_SHAKE_DEGREES = 1.5F;

    /**
     * Pose du revolver : 1re image de l'animation (arme en main), ou l'animation entière juste après
     * un tir. Pendant la charge du laser, le bras qui tient l'arme tremble un peu.
     */
    private static void gunPose(BbModel model, TransformationVisuals.Visual visual, BbAnimation gun, Player player,
                                float ageTicks, float shotScale, Map<BbModel.Bone, float[]> out) {
        float time = 0F;
        Integer shot = WeaponClient.shotStartTick(player);
        // Prise en main (sortie ou changement de variante) : animation dédiée tant qu'elle n'est pas finie
        BbAnimation equip = visual.equip(model);
        Integer equipStart = WeaponClient.equipStartTick(player);
        if (equip != null && equipStart != null && (shot == null || equipStart >= shot)) {
            float elapsed = (ageTicks - equipStart) / 20F;
            if (elapsed >= 0F && elapsed < equip.length()) {
                equip.pose(model, elapsed, visual.headBone(), out);
                return;
            }
        }
        // 3e revolver qui tourne sur le doigt : pose dédiée tant que le clic droit est maintenu
        BbAnimation turn = visual.turn(model);
        if (turn != null && WeaponClient.spinProgress(player) > 0F) {
            turn.pose(model, 0F, visual.headBone(), out);
            return;
        }
        if (shot != null) {
            float elapsed = (ageTicks - shot) / 20F;
            if (elapsed >= 0F && elapsed < gun.length()) {
                time = elapsed;
            }
        }
        gun.pose(model, time, visual.headBone(), out);
        if (time > 0F && shotScale != 1F) {
            // mouvement de tir atténué : mélange avec la pose de visée (1re image)
            Map<BbModel.Bone, float[]> aim = new HashMap<>();
            gun.pose(model, 0F, visual.headBone(), aim);
            for (Map.Entry<BbModel.Bone, float[]> e : out.entrySet()) {
                float[] base = aim.get(e.getKey());
                if (base != null) {
                    float[] p = e.getValue();
                    for (int i = 0; i < 6; i++) {
                        p[i] = base[i] + (p[i] - base[i]) * shotScale;
                    }
                }
            }
        }
        float charge = WeaponClient.chargeProgress(player);
        BbModel.Bone arm = visual.leftArmBone() == null ? null : model.bone(visual.leftArmBone());
        if (charge > 0F && arm != null) {
            float[] p = out.computeIfAbsent(arm, k -> new float[6]);
            double t = net.minecraft.Util.getMillis() / 1000.0;
            float a = CHARGE_SHAKE_DEGREES * charge;
            p[0] += a * (float) Math.sin(t * 71.0);
            p[1] += a * (float) Math.sin(t * 53.0 + 1.3);
            p[2] += a * (float) Math.sin(t * 89.0 + 2.1);
        }
    }

    /** Le revolver du modèle n'est visible que quand il est sorti. */
    private static void showWeapon(BbModel model, TransformationVisuals.Visual visual, Player player) {
        BbModel.Bone revolver = visual.revolverBone() == null ? null : model.bone(visual.revolverBone());
        if (revolver != null) {
            revolver.setHidden(WeaponClient.weaponOf(player) != V1Weapons.REVOLVER);
        }
        // lance-roquette : il remplace l'avant-bras et la main (seulement si son modèle existe)
        boolean noForearm = WeaponRenderer.replacesForearm(player)
                && TransformationModels.weapon("rocketlauncher") != null;
        for (String name : WeaponRenderer.FOREARM_HIDDEN_BONES) {
            BbModel.Bone bone = model.bone(name);
            if (bone != null) {
                bone.setHidden(noForearm);
            }
        }
    }

    // ------------------------------------------------------------------ 1re personne : les mains

    /** Fondu de l'animation de coup sur le bras en vue 1re personne. */
    private static final OneShotState FIRST_PERSON_ATTACK = new OneShotState(0.04F, 0F, 0.12F, false);
    private static final OneShotState FIRST_PERSON_PARRY = new OneShotState(0.03F, 0F, 0.15F, false);
    /** Hauteur des yeux de V1 au-dessus du pivot de sa tête (pixels Blockbench). */
    private static final float FIRST_PERSON_EYE_ABOVE_HEAD_PIVOT = 1.5F;
    /** Hauteur du bras à l'écran pendant un coup en 1re personne (blocs). */
    private static final float FIRST_PERSON_ARM_UP = 0.18F;
    /** 1re personne : rotation du bras de l'arme autour de l'épaule pour que le canon pointe droit devant (degrés). */
    private static final float FIRST_PERSON_GUN_YAW = 28F;
    /** 1re personne : force du mouvement de l'animation de tir (1 = comme en 3e personne). */
    private static final float FIRST_PERSON_SHOT_SCALE = 0.5F;

    /**
     * Main principale vide ou arme de V1 sortie : on dessine nous-mêmes les bras du modèle, sans le
     * mouvement de bras vanilla, pour y jouer les animations de coup et d'arme du modèle.
     */
    @SubscribeEvent
    static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        AbstractClientPlayer player = mc.player;
        if (player == null || player.isInvisible()) {
            return;
        }
        // Arme de V1 sortie : on dessine le bras qui la tient (avec l'arme) à la place des objets en main
        boolean weaponOut = WeaponClient.selected() != V1Weapons.NONE
                && V1Movement.isV1(ClientTransformationData.get(player.getId()));
        if (weaponOut) {
            event.setCanceled(true);
            if (event.getHand() != InteractionHand.MAIN_HAND) {
                return;
            }
        } else if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()) {
            return;
        }
        String id = ClientTransformationData.get(player.getId());
        BbModel model = id.isEmpty() ? null : TransformationModels.get(id);
        TransformationVisuals.Visual visual = id.isEmpty() ? null : TransformationVisuals.get(id);
        if (model == null || visual == null) {
            return;
        }
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        float ageTicks = player.tickCount + event.getPartialTick();

        // Les bras partent de leur pose idle (figée) et se mélangent vers l'arme et le coup
        model.resetPose();
        Map<BbModel.Bone, float[]> idlePose = new HashMap<>();
        BbAnimation idle = visual.idle(model);
        if (idle != null) {
            idle.pose(model, 0F, visual.headBone(), idlePose);
        }
        Map<BbModel.Bone, float[]> gunPose = new HashMap<>();
        BbAnimation gun = visual.revolver(model);
        boolean showGunArm = weaponOut && gun != null;
        if (showGunArm) {
            gunPose(model, visual, gun, player, ageTicks, FIRST_PERSON_SHOT_SCALE, gunPose);
        }
        Map<BbModel.Bone, float[]> attackPose = new HashMap<>();
        float w = 0F;
        Strike strike = strike(model, visual, player);
        if (strike != null) {
            w = FIRST_PERSON_ATTACK.update(strike.start(), ageTicks, strike.anim().length() / strike.speed());
            if (w > 0F) {
                strike.anim().pose(model, FIRST_PERSON_ATTACK.animTime * strike.speed(), visual.headBone(), attackPose);
            }
        }
        Map<BbModel.Bone, float[]> parryPose = new HashMap<>();
        float wParry = 0F;
        BbAnimation parry = visual.parry(model);
        if (parry != null) {
            wParry = FIRST_PERSON_PARRY.update(ParryEffects.parryStartTick(player), ageTicks, parry.length());
            if (wParry > 0F) {
                parry.pose(model, FIRST_PERSON_PARRY.animTime, visual.headBone(), parryPose);
            }
        }
        String gunArm = visual.leftArmBone();
        if (showGunArm) {
            // le bras qui tient l'arme garde la pose de l'arme pendant les coups
            model.removeFromPose(gunArm, attackPose);
            model.removeFromPose(gunArm, parryPose);
        }
        model.blendPoses(idlePose, idlePose, 0F, List.of(gunPose, attackPose, parryPose),
                new float[] { showGunArm ? 1F : 0F, w, wParry });

        boolean punching = FIRST_PERSON_ATTACK.weight > 0F || FIRST_PERSON_PARRY.weight > 0F;
        String punchArm = right ? visual.rightArmBone() : visual.leftArmBone();
        boolean drawPunchArm = punching && punchArm != null && model.bone(punchArm) != null
                && !(showGunArm && punchArm.equals(gunArm));
        boolean drawGunArm = showGunArm && gunArm != null && model.bone(gunArm) != null;
        if (!drawPunchArm && !drawGunArm) {
            event.setCanceled(true); // main vide hors des coups : rien à l'écran
            return;
        }

        // Les bras sont dessinés à leur vraie place sur le corps de V1, la caméra à la place de ses
        // yeux : un coup de poing ou une arme tendue vers l'avant arrive alors devant l'écran.
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(0F, FIRST_PERSON_ARM_UP, 0F); // un peu plus haut pour bien voir les bras
        poseStack.mulPose(Axis.YP.rotationDegrees(180F)); // le modèle regarde vers +Z, la caméra vers -Z
        float scale = visual.scale() / 16F;
        poseStack.scale(scale, scale, scale);
        if (visual.mirrored()) {
            poseStack.scale(-1F, 1F, 1F); // les bras passent de l'autre côté
        }
        // Caméra aux yeux de V1 (un peu au-dessus du pivot de la tête), pas à ceux du joueur vanilla
        float[] eye = visual.headPivot();
        poseStack.translate(-eye[0], -(eye[1] + FIRST_PERSON_EYE_ABOVE_HEAD_PIVOT), -eye[2]);
        showWeapon(model, visual, player);
        MultiBufferSource buffers = event.getMultiBufferSource();
        if (drawPunchArm) {
            // lancer de pièce : le bras un peu plus haut pour bien voir le pouce
            boolean coinThrow = strike != null && strike.anim() == visual.coinThrow(model);
            poseStack.pushPose();
            if (coinThrow) {
                poseStack.translate(0F, FIRST_PERSON_COIN_UP, 0F);
            }
            model.renderBone(punchArm, poseStack, buffers.getBuffer(RenderType.entityCutoutNoCull(model.texture())),
                    event.getPackedLight(), OverlayTexture.NO_OVERLAY);
            poseStack.popPose();
        }
        if (drawGunArm) {
            WeaponRenderer.attachToHand(model, player);
            float[] shoulder = visual.leftShoulder();
            poseStack.pushPose();
            if (shoulder != null) {
                // le bras reste droit devant au lieu de partir vers le centre de l'écran
                poseStack.translate(shoulder[0], shoulder[1], shoulder[2]);
                poseStack.mulPose(Axis.YP.rotationDegrees(FIRST_PERSON_GUN_YAW));
                poseStack.translate(-shoulder[0], -shoulder[1], -shoulder[2]);
            }
            model.renderBone(gunArm, poseStack, buffers.getBuffer(RenderType.entityCutoutNoCull(model.texture())),
                    event.getPackedLight(), OverlayTexture.NO_OVERLAY);
            poseStack.popPose();
        }
        poseStack.popPose();
        if (drawGunArm) {
            WeaponRenderer.renderAtHand(player, buffers, event.getPackedLight(), OverlayTexture.NO_OVERLAY, true);
        }
        event.setCanceled(true);
    }

    /** Bras dessiné par Minecraft dans les autres cas (ex : en tenant une carte). */
    @SubscribeEvent
    static void onRenderArm(RenderArmEvent event) {
        AbstractClientPlayer player = event.getPlayer();
        String id = ClientTransformationData.get(player.getId());
        if (id.isEmpty()) {
            return;
        }
        BbModel model = TransformationModels.get(id);
        TransformationVisuals.Visual visual = TransformationVisuals.get(id);
        if (model == null || visual == null) {
            return;
        }
        model.resetPose();
        // event.getArm() est le côté de l'écran : en miroir, c'est l'os du bras opposé qui s'y trouve
        boolean rightSide = event.getArm() == HumanoidArm.RIGHT;
        if (renderArm(model, visual, rightSide != visual.mirrored(), event.getPoseStack(),
                event.getMultiBufferSource(), event.getPackedLight())) {
            event.setCanceled(true);
        }
    }

    /**
     * Dessine un bras du modèle, avec la pose déjà appliquée. Faux si le modèle n'a pas ce bras.
     */
    private static boolean renderArm(BbModel model, TransformationVisuals.Visual visual, boolean right,
                                     PoseStack poseStack, MultiBufferSource buffers, int light) {
        String bone = right ? visual.rightArmBone() : visual.leftArmBone();
        float[] shoulder = right ? visual.rightShoulder() : visual.leftShoulder();
        if (bone == null || shoulder == null || model.bone(bone) == null) {
            return false;
        }
        // `right` désigne l'os ; en miroir il est dessiné du côté opposé
        boolean rightSide = right != visual.mirrored();
        poseStack.pushPose();
        // Même point d'accroche que le bras vanilla (épaule à x = ±5, y = 2 pixels)
        poseStack.translate((rightSide ? -5F : 5F) / 16F, 2F / 16F, 0F);
        float scale = visual.handScale() / 16F;
        poseStack.scale(scale, scale, scale);
        poseStack.scale(-1F, -1F, 1F); // repère Minecraft -> repère Blockbench
        // Le bras du modèle est à l'horizontale (T-pose) : on le fait pendre vers le bas
        poseStack.mulPose(Axis.ZP.rotationDegrees(rightSide ? 90F : -90F));
        if (visual.mirrored()) {
            poseStack.scale(-1F, 1F, 1F);
        }
        poseStack.translate(-shoulder[0], -shoulder[1], -shoulder[2]);
        model.renderBone(bone, poseStack, buffers.getBuffer(RenderType.entityCutoutNoCull(model.texture())),
                light, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
        return true;
    }
}
