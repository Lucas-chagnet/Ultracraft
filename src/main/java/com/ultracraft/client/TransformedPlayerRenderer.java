package com.ultracraft.client;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.ultracraft.Ultracraft;
import com.ultracraft.client.model.BbAnimation;
import com.ultracraft.client.model.BbModel;
import com.ultracraft.client.model.TransformationModels;
import com.ultracraft.client.model.TransformationVisuals;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderArmEvent;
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
                // Pendant le dash (qui recouvre tout), la course s'efface : à la fin du dash on revient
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
    /** État de l'animation de dash de chaque joueur. */
    private static final Map<Integer, DashState> DASH_STATE = new HashMap<>();
    /** Fondu d'entrée du dash, en secondes (court : le dash ne dure que 0.25s). */
    private static final float DASH_FADE_IN = 0.05F;
    /** Après la fin de l'animation, temps pendant lequel la dernière image reste avant le fondu de sortie. */
    private static final float DASH_HOLD = 0.1F;
    /** Fondu de sortie du dash, en secondes. */
    private static final float DASH_FADE_OUT = 0.15F;

    private static final class DashState {
        int startTick = Integer.MIN_VALUE;
        float weight;
        float lastAge;
        /** Dash relancé avant la fin du précédent : on garde la dernière image au lieu de rejouer l'animation. */
        boolean chained;
        float animTime;

        /** Avance l'état et renvoie le poids du dash (0 = pas de dash, 1 = dash), lissé. */
        float update(Integer start, float ageTicks, float length) {
            float age = ageTicks / 20F;
            float dt = Mth.clamp(age - lastAge, 0F, 0.1F);
            lastAge = age;
            if (start != null && start != startTick) {
                chained = weight > 0F && startTick != Integer.MIN_VALUE;
                startTick = start;
            }
            float elapsed = start == null ? -1F : (ageTicks - start) / 20F;
            boolean active = elapsed >= 0F && elapsed <= length + DASH_HOLD;
            weight = active ? Math.min(1F, weight + dt / DASH_FADE_IN) : Math.max(0F, weight - dt / DASH_FADE_OUT);
            if (weight <= 0F) {
                chained = false;
            }
            animTime = chained ? length : Mth.clamp(elapsed, 0F, length);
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

        float limbSpeed = Math.min(1F, player.walkAnimation.speed(partialTick));
        float ageTicks = player.tickCount + partialTick;
        float ageSeconds = ageTicks / 20F;

        model.resetPose();

        // Repos : joué aussi pendant la marche. Si une animation de course existe,
        // on passe progressivement de idle à course selon la vitesse.
        BbAnimation idle = visual.idle(model);
        BbAnimation run = visual.run(model);
        BbAnimation dash = visual.dash(model);

        // Dash : se mélange (avec fondu) par-dessus idle/course
        Map<BbModel.Bone, float[]> dashPose = new HashMap<>();
        float dashWeight = 0F;
        if (dash != null) {
            DashState dashState = DASH_STATE.computeIfAbsent(player.getId(), k -> new DashState());
            dashWeight = dashState.update(V1MovementClient.dashStartTick(player), ageTicks, dash.length());
            if (dashWeight > 0F) {
                dash.pose(model, dashState.animTime, visual.headBone(), dashPose);
            }
        }

        if (run != null || dashWeight > 0F) {
            // Fondu idle -> course par quaternions. La tête n'est pas animée par la course : elle suit le regard.
            Map<BbModel.Bone, float[]> idlePose = new HashMap<>();
            Map<BbModel.Bone, float[]> runPose = new HashMap<>();
            if (idle != null) {
                idle.pose(model, ageSeconds * visual.idleSpeed(), null, idlePose);
            }
            if (run == null) {
                model.blendPoses(idlePose, idlePose, 0F, dashPose, dashWeight);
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
                float w = state.update(moved > MOVING_THRESHOLD, dashWeight > 0F, ageSeconds, phase, run.length(), visual.runSpeed());
                run.pose(model, state.runTime, visual.headBone(), runPose);
                BbModel.Bone headBone = visual.headBone() == null ? null : model.bone(visual.headBone());
                if (headBone != null && idlePose.containsKey(headBone)) {
                    runPose.put(headBone, idlePose.get(headBone)); // la tête garde l'idle
                }
                model.blendPoses(idlePose, runPose, w, dashPose, dashWeight);
            }
        } else if (idle != null) {
            idle.apply(model, ageSeconds * visual.idleSpeed(), 1F);
        }

        // Coup : l'animation remplace la pose des os qu'elle anime, et se joue en entier
        BbAnimation attack = visual.attack(model);
        if (attack != null) {
            float elapsed = attackElapsedSeconds(player, partialTick);
            if (elapsed >= 0 && elapsed <= Math.max(attack.length(), 0.25F)) {
                model.resetBones(attack.tracks().keySet());
                attack.apply(model, elapsed, 1F);
            }
        }

        // La tête suit le regard ; certains os enfants (le cou) restent fixes
        BbModel.Bone head = visual.headBone() == null ? null : model.bone(visual.headBone());
        if (head != null) {
            head.setLook(headPitch, -netHeadYaw, visual.headPivot());
            for (String name : visual.fixedUnderHead()) {
                BbModel.Bone bone = model.bone(name);
                if (bone != null) {
                    bone.setIgnoreParentLook(true);
                }
            }
        }

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw)); // le modèle Blockbench regarde vers +Z
        float scale = visual.scale() / 16F;
        poseStack.scale(scale, scale, scale);
        model.render(poseStack, event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(model.texture())),
                event.getPackedLight(), LivingEntityRenderer.getOverlayCoords(player, 0F));
        poseStack.popPose();
    }

    /** Secondes depuis le début du dernier coup, ou -1 si aucun. */
    private static float attackElapsedSeconds(Player player, float partialTick) {
        if (player.swinging) {
            int start = player.tickCount - Math.max(player.swingTime, 0);
            Integer known = ATTACK_START.get(player.getId());
            if (known == null || start > known + 1) {
                ATTACK_START.put(player.getId(), start);
            }
        }
        Integer start = ATTACK_START.get(player.getId());
        if (start == null || start > player.tickCount) {
            ATTACK_START.remove(player.getId());
            return -1;
        }
        return (player.tickCount - start + partialTick) / 20F;
    }

    // ------------------------------------------------------------------ 1re personne : les mains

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
        boolean right = event.getArm() == HumanoidArm.RIGHT;
        String bone = right ? visual.rightArmBone() : visual.leftArmBone();
        float[] shoulder = right ? visual.rightShoulder() : visual.leftShoulder();
        if (bone == null || shoulder == null || model.bone(bone) == null) {
            return;
        }
        event.setCanceled(true);

        model.resetPose();
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        // Même point d'accroche que le bras vanilla (épaule à x = ±5, y = 2 pixels)
        poseStack.translate((right ? -5F : 5F) / 16F, 2F / 16F, 0F);
        float scale = visual.handScale() / 16F;
        poseStack.scale(scale, scale, scale);
        poseStack.scale(-1F, -1F, 1F); // repère Minecraft -> repère Blockbench
        // Le bras du modèle est à l'horizontale (T-pose) : on le fait pendre vers le bas
        poseStack.mulPose(Axis.ZP.rotationDegrees(right ? 90F : -90F));
        poseStack.translate(-shoulder[0], -shoulder[1], -shoulder[2]);
        model.renderBone(bone, poseStack,
                event.getMultiBufferSource().getBuffer(RenderType.entityCutoutNoCull(model.texture())),
                event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
    }
}
