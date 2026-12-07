package com.ultracraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.ultracraft.client.model.BbModel;
import com.ultracraft.client.model.TransformationModels;
import com.ultracraft.weapon.V1Weapons;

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
            return variant == V1Weapons.REVOLVER_MARKSMAN ? "marksman" : "revolver";
        }
        return null;
    }

    /** Arme du joueur à dessiner, ou null s'il n'en tient pas (ou si son modèle manque). */
    private static BbModel weaponModel(Player player) {
        String name = modelName(WeaponClient.weaponOf(player), WeaponClient.variantOf(player));
        return name == null ? null : TransformationModels.weapon(name);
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
        if (hand == null) {
            return;
        }
        if (weaponModel(player) == null) {
            hand.setAttachment(null);
            return;
        }
        hand.setAttachment(poseStack -> handPose = poseStack.last().copy());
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
        poseStack.translate(HAND_POINT[0], HAND_POINT[1], HAND_POINT[2]);
        poseStack.mulPose(Axis.XP.rotationDegrees(GRIP_ROLL_DEGREES));
        float scale = firstPerson ? GUN_SCALE_FIRST_PERSON : GUN_SCALE;
        poseStack.scale(scale, scale, scale);
        poseStack.translate(-GRIP_POINT[0], -GRIP_POINT[1], -GRIP_POINT[2]);
        weapon.resetPose();
        weapon.render(poseStack, buffers.getBuffer(RenderType.entityCutoutNoCull(weapon.texture())), light, overlay);
    }
}
