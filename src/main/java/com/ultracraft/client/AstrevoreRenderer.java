package com.ultracraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.ultracraft.Ultracraft;
import com.ultracraft.boss.Astrevore;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.VoxelShape;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.model.data.EntityModelData;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * Rendu de l'Astrévore (GeckoLib) : agrandi, incliné selon sa trajectoire (piqué, montée), la tête et le
 * cou suivent sa cible, et au sol ses pattes se posent sur le relief (une patte sur une bosse se plie,
 * le corps descend si le sol se dérobe sous une patte). Les réacteurs et les parties vives brillent.
 */
public class AstrevoreRenderer extends GeoEntityRenderer<Astrevore> {
    /** Hauteur (en blocs, avant agrandissement) du centre autour duquel le corps s'incline. */
    private static final float PITCH_PIVOT = Astrevore.PITCH_PIVOT / 16F;

    public AstrevoreRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        shadowRadius = 5F;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }

    @Override
    protected void applyRotations(Astrevore dragon, PoseStack poseStack, float ageInTicks, float rotationYaw,
            float partialTick, float nativeScale) {
        super.applyRotations(dragon, poseStack, ageInTicks, rotationYaw, partialTick, nativeScale);
        float s = Astrevore.MODEL_SCALE;
        // la tête du modèle Blockbench est vers +Z (le "sud") : on le retourne pour qu'il vole tête en avant
        poseStack.mulPose(Axis.YP.rotationDegrees(180F));
        float pitch = dragon.getViewXRot(partialTick);
        poseStack.translate(0, PITCH_PIVOT * s, 0);
        poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(dragon.getViewRoll(partialTick))); // penche dans les virages
        poseStack.translate(0, -PITCH_PIVOT * s, 0);
        poseStack.scale(s, s, s); // le sol de Blockbench (y = 0) est le sol du monde
    }

    /** Modèle : fichiers geo/animations/texture "astrevore" + ajustements faits par le code. */
    static final class Model extends DefaultedEntityGeoModel<Astrevore> {
        private static final String[] NECK = { "neck_1", "neck_2", "neck_3", "neck_4", "head" };
        /** Pattes : avant gauche, avant droite, arrière gauche, arrière droite. */
        private static final String[] THIGHS = { "leg_fl_thigh", "leg_fr_thigh", "leg_hl_thigh", "leg_hr_thigh" };
        private static final String[] SHINS = { "leg_fl_shin", "leg_fr_shin", "leg_hl_shin", "leg_hr_shin" };
        /** Position des pieds dans le modèle (x : côté, z : avant), en unités Blockbench. */
        private static final float[][] FEET = { { 5F, 1.7F }, { -5F, 1.7F }, { 4.5F, -17.3F }, { -4.5F, -17.3F } };
        /** Longueur d'un segment de patte (cuisse ou tibia), en unités Blockbench. */
        private static final float LEG_SEGMENT = 5.5F;
        private static final float MAX_BEND = 1.1F;
        /** Le corps descend d'au plus ça (blocs) quand le sol manque sous des pattes. */
        private static final float MAX_DROP = 0.8F;

        Model() {
            super(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "astrevore"));
        }

        @Override
        public void setCustomAnimations(Astrevore dragon, long instanceId, AnimationState<Astrevore> state) {
            super.setCustomAnimations(dragon, instanceId, state);
            lookAtTarget(state);
            placeFeet(dragon);
        }

        /** Le regard (gauche/droite) est réparti sur tout le cou. L'inclinaison haut/bas n'est pas reprise :
         *  c'est celle de tout le corps (piqué, montée), déjà appliquée par le rendu. */
        private void lookAtTarget(AnimationState<Astrevore> state) {
            EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
            if (data == null) {
                return;
            }
            float yaw = Mth.clamp(data.netHeadYaw(), -70F, 70F) * Mth.DEG_TO_RAD / NECK.length;
            for (String name : NECK) {
                getBone(name).ifPresent(b -> {
                    b.setRotY(b.getRotY() + yaw);
                });
            }
        }

        /** Pieds posés sur le relief quand il est au sol. */
        private void placeFeet(Astrevore dragon) {
            float[] wanted = new float[4];
            if (!dragon.isFlying() && dragon.onGround()) {
                float yaw = dragon.yBodyRot * Mth.DEG_TO_RAD;
                double fx = -Mth.sin(yaw), fz = Mth.cos(yaw); // avant
                double lx = Mth.cos(yaw), lz = Mth.sin(yaw); // gauche
                float unit = Astrevore.MODEL_SCALE / 16F;
                for (int i = 0; i < 4; i++) {
                    double x = dragon.getX() + (lx * FEET[i][0] + fx * FEET[i][1]) * unit;
                    double z = dragon.getZ() + (lz * FEET[i][0] + fz * FEET[i][1]) * unit;
                    wanted[i] = (float) (groundHeight(dragon.level(), x, dragon.getY(), z) - dragon.getY());
                }
            }
            float drop = 0;
            for (int i = 0; i < 4; i++) {
                dragon.legOffsets[i] = Mth.lerp(0.15F, dragon.legOffsets[i], wanted[i]);
                drop = Math.min(drop, dragon.legOffsets[i]);
            }
            drop = Math.max(drop, -MAX_DROP);
            float toModel = 16F / Astrevore.MODEL_SCALE;
            if (drop < 0) {
                float d = drop * toModel;
                getBone("root").ifPresent(b -> b.setPosY(b.getPosY() + d));
            }
            for (int i = 0; i < 4; i++) {
                // hauteur dont ce pied doit monter par rapport au corps : la patte se plie d'autant
                float rise = (dragon.legOffsets[i] - drop) * toModel;
                if (rise < 0.05F) {
                    continue;
                }
                float bend = (float) Math.min(MAX_BEND, Math.acos(Mth.clamp(1F - rise / (2F * LEG_SEGMENT), -1F, 1F)));
                GeoBone thigh = getBone(THIGHS[i]).orElse(null);
                GeoBone shin = getBone(SHINS[i]).orElse(null);
                if (thigh == null || shin == null) {
                    continue;
                }
                thigh.setRotX(thigh.getRotX() + bend);
                shin.setRotX(shin.getRotX() - 2F * bend);
            }
        }

        /** Haut du sol solide sous un point (cherche un peu au-dessus et en dessous). */
        private static double groundHeight(Level level, double x, double y, double z) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            int top = Mth.floor(y + 1.2);
            for (int by = top; by >= Mth.floor(y - 2); by--) {
                pos.set(Mth.floor(x), by, Mth.floor(z));
                VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
                if (!shape.isEmpty()) {
                    return by + shape.max(net.minecraft.core.Direction.Axis.Y);
                }
            }
            return y - 2;
        }
    }
}
