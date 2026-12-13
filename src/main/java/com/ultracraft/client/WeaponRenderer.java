package com.ultracraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.ultracraft.client.model.BbAnimation;
import com.ultracraft.client.model.BbModel;
import com.ultracraft.client.model.TransformationModels;
import com.ultracraft.weapon.V1Weapons;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.player.Player;

/**
 * Dessin des armes de V1, chacune dans son propre fichier .bbmodel (weapons/&lt;nom&gt;.bbmodel) :
 * toujours accrochée à la main de V1 (en 3e comme en 1re personne).
 */
public final class WeaponRenderer {
    /** Os de la main qui tient l'arme dans le modèle de V1. */
    private static final String HAND_BONE = "maingauche";
    /** Point de la main où se trouve la crosse (pixels du modèle de V1). */
    private static final float[] HAND_POINT = { 9.6F, 10.9F, -1.7F };
    /** Point de la crosse dans le fichier de l'arme (pixels du fichier de l'arme). */
    private static final float[] GRIP_POINT = { -1.0F, 5.0F, 0F };
    /** Pendant que le 3e revolver tourne : il est accroché au bout de l'index de V1 (os et point, pixels de V1). */
    private static final String FINGER_BONE = "doigh5";
    private static final float[] FINGER_POINT = { 10.4F, 11.0F, -1.44F };
    /** Point de l'arme posé sur le doigt : le centre de sa rotation (os "bone" du fichier de l'arme). */
    private static final float[] SPIN_PIVOT = { -0.49451F, 5.09541F, 0.01158F };
    /**
     * Lance-roquette : il remplace l'avant-bras (caché avec la main) et se fixe au coude.
     * Os de l'avant-bras, point du coude (pixels de V1) et point de l'arme fixé au coude (pixels du fichier).
     */
    private static final String FOREARM_BONE = "avantbrasgauche";
    public static final String[] FOREARM_HIDDEN_BONES = { "avantbrasgauche", "maingauche" };
    private static final float[] ELBOW_POINT = { 5.15F, 10.87F, -1.7F };
    /**
     * Arrière du lance-roquette (pixels de son fichier), collé au coude. Le fichier est fait sur un bras
     * droit (canon vers -X) : il est retourné en miroir pour le bras gauche de V1.
     */
    private static final float[] LAUNCHER_GRIP_POINT = { -1.6F, 5.5F, 0.1F };
    /** Animation du lance-roquette jouée à chaque tir. */
    private static final String LAUNCHER_FIRE_ANIMATION = "fire";

    /** L'arme sortie remplace-t-elle l'avant-bras ? (lance-roquette) */
    public static boolean replacesForearm(Player player) {
        return WeaponClient.weaponOf(player) == V1Weapons.ROCKET_LAUNCHER;
    }

    /**
     * Rotation de l'arme autour de son canon dans la main (degrés). Le canon suit l'axe X de la main ;
     * à 90°, le dessus de l'arme suit l'axe Z de la main (le haut dans l'animation « revolver »).
     */
    private static final float GRIP_ROLL_DEGREES = 90F;
    /** Taille de l'arme par rapport à son fichier (1 = taille du fichier), en 3e et en 1re personne. */
    private static final float GUN_SCALE = 1.6F;
    private static final float GUN_SCALE_FIRST_PERSON = 2.4F;

    private WeaponRenderer() {
    }

    /** Fichier de l'arme selon l'arme et sa variante (weapons/<nom>.bbmodel). */
    private static String modelName(int weapon, int variant) {
        if (weapon == V1Weapons.REVOLVER) {
            if (variant == V1Weapons.REVOLVER_MARKSMAN) {
                return "marksman";
            }
            return variant == V1Weapons.REVOLVER_SHARPSHOOTER ? "slamrevolver" : "revolver";
        }
        if (weapon == V1Weapons.ROCKET_LAUNCHER) {
            if (variant == V1Weapons.ROCKET_SRS) {
                return "rocketlauncher_green";
            }
            return variant == V1Weapons.ROCKET_FIRESTARTER ? "rocketlauncher_red" : "rocketlauncher";
        }
        return null;
    }

    /** Arme du joueur à dessiner, ou null s'il n'en tient pas (ou si son modèle manque). */
    private static BbModel weaponModel(Player player) {
        String name = modelName(WeaponClient.weaponOf(player), WeaponClient.variantOf(player));
        return name == null ? null : TransformationModels.weapon(name);
    }

    /** Animation du barillet du 3e revolver, et sa vitesse (tours d'animation par seconde) à pleine charge. */
    private static final String SPIN_ANIMATION = "rotate";
    static final float SPIN_MAX_SPEED = 7F;
    /** Inclinaison de l'arme sur le côté pendant que le barillet tourne (degrés). */
    private static final float SPIN_TILT_DEGREES = 0F;
    private static float spinTime;
    private static long lastSpinMs = -1;

    /** Tours d'animation par seconde selon la charge : accélère de plus en plus (courbe au carré). */
    static float spinSpeed(float progress) {
        return 0.5F + progress * progress * (SPIN_MAX_SPEED - 0.5F);
    }

    /** Le 3e revolver tourne sur le doigt (clic droit maintenu). */
    private static boolean onFinger(Player player) {
        return WeaponClient.spinProgress(player) > 0F;
    }

    /** Lance-roquette : son animation de tir, jouée une fois à chaque roquette. */
    private static void animateFire(Player player, BbModel weapon) {
        BbAnimation fire = weapon.animation(LAUNCHER_FIRE_ANIMATION);
        Integer shot = WeaponClient.shotStartTick(player);
        if (fire == null || shot == null) {
            return;
        }
        float elapsed = (player.tickCount + Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true) - shot) / 20F;
        if (elapsed >= 0F && elapsed < fire.length()) {
            fire.apply(weapon, elapsed, 1F);
        }
    }

    /** Le barillet tourne de plus en plus vite pendant la charge du 3e revolver. */
    private static void animateSpin(Player player, BbModel weapon) {
        BbAnimation anim = weapon.animation(SPIN_ANIMATION);
        float progress = WeaponClient.spinProgress(player);
        long now = Util.getMillis();
        if (anim == null || progress <= 0F) {
            spinTime = 0F;
            lastSpinMs = -1;
            return;
        }
        if (lastSpinMs >= 0) {
            float dt = Math.min(0.1F, (now - lastSpinMs) / 1000F);
            // accélère de plus en plus (courbe au carré) jusqu'à la pleine charge
            spinTime = (spinTime + dt * spinSpeed(progress)) % anim.length();
        }
        lastSpinMs = now;
        anim.apply(weapon, spinTime, 1F);
    }

    /** Repère de la main relevé pendant le dessin du corps (null si aucune arme à dessiner). */
    private static PoseStack.Pose handPose;

    /**
     * 3e personne, avant de dessiner le corps : relève la position de la main qui tient l'arme.
     * L'arme est dessinée ensuite avec {@link #renderAtHand} (pas pendant le corps : elle a sa propre
     * texture, et changer de texture au milieu du dessin du corps ferait planter le jeu).
     */
    public static void attachToHand(BbModel body, Player player) {
        handPose = null;
        BbModel.Bone hand = body.bone(HAND_BONE);
        BbModel.Bone finger = body.bone(FINGER_BONE);
        BbModel.Bone forearm = body.bone(FOREARM_BONE);
        if (hand != null) {
            hand.setAttachment(null);
        }
        if (forearm != null) {
            forearm.setAttachment(null);
        }
        if (finger != null) {
            finger.setAttachment(null);
        }
        if (weaponModel(player) == null) {
            return;
        }
        // en train de tourner : sur le doigt, sinon dans la main
        BbModel.Bone holder = onFinger(player) && finger != null ? finger : hand;
        if (replacesForearm(player) && forearm != null) {
            holder = forearm; // lance-roquette : fixé au coude, à la place de l'avant-bras
        }
        if (holder != null) {
            holder.setAttachment(poseStack -> handPose = poseStack.last().copy());
        }
    }

    /** 3e personne, après avoir dessiné le corps : dessine l'arme dans la main. */
    public static void renderAtHand(Player player, MultiBufferSource buffers, int light, int overlay,
                                    boolean firstPerson) {
        PoseStack.Pose pose = handPose;
        handPose = null;
        BbModel weapon = weaponModel(player);
        if (pose == null || weapon == null) {
            return;
        }
        PoseStack poseStack = new PoseStack();
        poseStack.last().pose().set(pose.pose());
        poseStack.last().normal().set(pose.normal());
        boolean finger = onFinger(player);
        float[] at = finger ? FINGER_POINT : HAND_POINT;
        float[] grip = finger ? SPIN_PIVOT : GRIP_POINT;
        if (replacesForearm(player)) {
            at = ELBOW_POINT;
            grip = LAUNCHER_GRIP_POINT;
        }
        poseStack.translate(at[0], at[1], at[2]);
        // 3e revolver en train de tourner : l'arme penche sur le côté (vite, dès le début de la charge)
        float tilt = SPIN_TILT_DEGREES * Math.min(1F, WeaponClient.spinProgress(player) * 5F);
        poseStack.mulPose(Axis.XP.rotationDegrees(GRIP_ROLL_DEGREES + tilt));
        float scale = firstPerson ? GUN_SCALE_FIRST_PERSON : GUN_SCALE;
        poseStack.scale(scale, scale, scale);
        boolean launcher = replacesForearm(player);
        if (launcher) {
            poseStack.scale(-1F, 1F, 1F); // fait pour un bras droit : miroir pour le bras gauche
        }
        poseStack.translate(-grip[0], -grip[1], -grip[2]);
        weapon.resetPose();
        animateSpin(player, weapon);
        if (launcher) {
            animateFire(player, weapon);
        }
        weapon.render(poseStack, buffers.getBuffer(RenderType.entityCutoutNoCull(weapon.texture())), light, overlay);
    }
}
