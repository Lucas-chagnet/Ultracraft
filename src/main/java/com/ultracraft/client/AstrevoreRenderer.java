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
    /** Position (avant/arrière, en blocs avant agrandissement) des pattes arrière, pivot quand il se cabre. */
    private static final float HIND_Z = -17.3F / 16F;
    /** Angle max quand il se cabre pour piétiner (degrés). */
    private static final float REAR_MAX = 35F;

    private static float smooth(float x) {
        x = Mth.clamp(x, 0F, 1F);
        return x * x * (3F - 2F * x);
    }

    /** Se cabre (piétinement) : monte, tient, puis s'écrase au moment du choc. */
    static float rearAngle(Astrevore dragon, float partialTick) {
        if (dragon.getState() != Astrevore.STATE_STOMP) {
            return 0F;
        }
        float t = dragon.stateTime(partialTick);
        float slam = Astrevore.STOMP_HIT - 2;
        if (t < slam - 4) {
            return REAR_MAX * smooth(t / (slam - 4));
        }
        if (t < slam) {
            return REAR_MAX;
        }
        if (t < slam + 3) {
            return Mth.lerp((t - slam) / 3F, REAR_MAX, -3F);
        }
        return Mth.lerp(smooth((t - slam - 3) / (Astrevore.STOMP_TICKS - slam - 3)), -3F, 0F);
    }

    public AstrevoreRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        shadowRadius = 5F;
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        addRenderLayer(new AstrevoreSaddleLayer(this));
    }

    /** Bouts des ailes-réacteurs (unités Blockbench, dans l'os de l'aile au repos ; x pour l'aile gauche). */
    private static final float[] WING_TIP = { 18F, 17F, -8F };
    private static final String[] WING_BONES = { "wing", "wing2" };

    @Override
    public void render(Astrevore dragon, float entityYaw, float partialTick, PoseStack poseStack,
                       net.minecraft.client.renderer.MultiBufferSource buffers, int packedLight) {
        super.render(dragon, entityYaw, partialTick, poseStack, buffers, packedLight);
        // où sont vraiment les bouts des ailes une fois animées (vol stationnaire : tournées vers le bas)
        for (int i = 0; i < 2; i++) {
            GeoBone bone = getGeoModel().getBone(WING_BONES[i]).orElse(null);
            if (bone == null) {
                continue;
            }
            if (!bone.isTrackingMatrices()) {
                bone.setTrackingMatrices(true); // pris en compte dès l'image suivante
                continue;
            }
            float x = Math.copySign(WING_TIP[0], bone.getPivotX());
            org.joml.Vector4f p = new org.joml.Vector4f((x - bone.getPivotX()) / 16F, (WING_TIP[1] - bone.getPivotY()) / 16F,
                    (WING_TIP[2] - bone.getPivotZ()) / 16F, 1F);
            bone.getWorldSpaceMatrix().transform(p);
            dragon.hoverTips[i] = new net.minecraft.world.phys.Vec3(p.x, p.y, p.z);
        }
        dragon.hoverTipsTick = dragon.tickCount;
    }

    @Override
    protected void applyRotations(Astrevore dragon, PoseStack poseStack, float ageInTicks, float rotationYaw,
            float partialTick, float nativeScale) {
        super.applyRotations(dragon, poseStack, ageInTicks, rotationYaw, partialTick, nativeScale);
        float s = Astrevore.MODEL_SCALE;
        // la tête du modèle Blockbench est vers +Z (le "sud") : on le retourne pour qu'il vole tête en avant
        poseStack.mulPose(Axis.YP.rotationDegrees(180F));
        // au sol : le corps suit la pente sous ses pattes et se met à la hauteur où ses pieds touchent le sol
        AstrevoreLegs.fitBody(dragon, partialTick);
        poseStack.translate(0, dragon.fitOffset, 0);
        poseStack.translate(0, 0, dragon.zMid * s);
        poseStack.mulPose(Axis.XP.rotationDegrees(dragon.fitPitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(dragon.fitRoll));
        poseStack.translate(0, 0, -dragon.zMid * s);
        float pitch = dragon.getViewXRot(partialTick);
        poseStack.translate(0, PITCH_PIVOT * s, 0);
        poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(dragon.getViewRoll(partialTick))); // penche dans les virages
        poseStack.translate(0, -PITCH_PIVOT * s, 0);
        float rear = rearAngle(dragon, partialTick);
        if (rear != 0F) {
            // piétinement : il se cabre en pivotant sur ses pattes arrière
            poseStack.translate(0, 0, HIND_Z * s);
            poseStack.mulPose(Axis.XP.rotationDegrees(-rear));
            poseStack.translate(0, 0, -HIND_Z * s);
        }
        poseStack.scale(s, s, s); // le sol de Blockbench (y = 0) est le sol du monde
    }

    /** Modèle : fichiers geo/animations/texture "astrevore" + ajustements faits par le code. */
    static final class Model extends DefaultedEntityGeoModel<Astrevore> {
        private static final String[] NECK = { "neck_1", "neck_2", "neck_3", "neck_4", "head" };
        /** Pattes : avant gauche, avant droite, arrière gauche, arrière droite. */
        private static final String[] THIGHS = { "leg_fl_thigh", "leg_fr_thigh", "leg_hl_thigh", "leg_hr_thigh" };
        private static final String[] SHINS = { "leg_fl_shin", "leg_fr_shin", "leg_hl_shin", "leg_hr_shin" };
        private final AstrevoreLegs legs = new AstrevoreLegs();

        Model() {
            super(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "astrevore"));
        }

        @Override
        public void setCustomAnimations(Astrevore dragon, long instanceId, AnimationState<Astrevore> state) {
            super.setCustomAnimations(dragon, instanceId, state);
            lookAtTarget(state);
            float pt = (float) state.getPartialTick();
            legs.apply(this, dragon, pt);
            flightPose(dragon, pt);
            attackPose(dragon, pt);
            subduedPose(dragon, pt);
        }

        /**
         * À bout de forces (en attendant qu'on le soigne) : le cou tombe jusqu'au sol, la tête reste à plat,
         * la gueule entrouverte, la queue traîne, et il respire lentement. Les ailes ne sont pas touchées.
         */
        private void subduedPose(Astrevore dragon, float pt) {
            float k = smooth(Mth.lerp(pt, dragon.subduedO, dragon.subdued));
            if (k < 0.01F) {
                return;
            }
            float breath = Mth.sin((dragon.tickCount + pt) * 0.06F) * 0.03F;
            for (int i = 0; i < NECK.length - 1; i++) {
                getBone(NECK[i]).ifPresent(b -> b.setRotX(b.getRotX() + (0.2F + breath) * k));
            }
            getBone("head").ifPresent(b -> b.setRotX(b.getRotX() - 0.35F * k));
            getBone("jaw").ifPresent(b -> b.setRotX(b.getRotX() + (0.25F + breath * 2) * k));
            for (String name : TAIL) {
                getBone(name).ifPresent(b -> b.setRotX(b.getRotX() - 0.05F * k));
            }
        }

        private static final String[] TAIL = { "tail_1", "tail_2", "tail_3", "tail_4", "tail_5", "tail_6" };
        /** Cou (par os, en radians) : regard dans le virage par degré de virage par tick. */
        private static final float NECK_TURN = 0.02F;
        /** Part du tangage du corps que chaque os du cou compense (5 os : la tête reste à ~70 % du piqué). */
        private static final float NECK_LEVEL = 0.06F;
        /** Le cou devance les remontées et les piqués (par degré de tangage par tick). */
        private static final float NECK_PITCH_LEAD = 0.015F;
        /** Queue (par segment) : courbure dans le virage et selon le tangage. */
        private static final float TAIL_TURN = 0.03F;
        private static final float TAIL_PITCH = 0.025F;
        /** Pattes : balancement par bloc/tick² d'accélération (elles traînent en arrière quand il accélère). */
        private static final float LEG_SWING = 0.6F;

        /**
         * Vol, par-dessus l'animation (les ailes n'y sont pas touchées) : le cou regarde dans les virages et
         * garde la tête plus droite que le corps quand il pique ou remonte ; la queue suit la trajectoire
         * avec du retard et ondule (souple en vol lent, tendue à pleine vitesse) ; les pattes ballottent
         * avec les accélérations et se replient en piqué. Apparaît au décollage, s'efface à l'atterrissage.
         */
        private void flightPose(Astrevore dragon, float pt) {
            float air = 1F - dragon.groundBlend;
            if (air < 0.01F) {
                return;
            }
            float t = dragon.tickCount + pt;
            float turn = Mth.lerp(pt, dragon.flightTurnO, dragon.flightTurn);
            float pitchRate = Mth.lerp(pt, dragon.flightPitchRateO, dragon.flightPitchRate);
            float speed = Mth.lerp(pt, dragon.flightSpeedO, dragon.flightSpeed);
            float accel = Mth.lerp(pt, dragon.flightAccelO, dragon.flightAccel);
            float pitch = dragon.getViewXRot(pt); // positif : nez vers le bas
            float fast = Mth.clamp(speed / 3F, 0F, 1F);
            float dive = Mth.clamp((pitch - 20F) / 40F, 0F, 1F) * fast;
            for (int i = 0; i < NECK.length; i++) {
                float phase = t * 0.08F - i * 0.55F;
                float yaw = (Mth.clamp(turn * NECK_TURN, -0.2F, 0.2F) + Mth.sin(phase) * 0.02F * (1F - fast * 0.5F)) * air;
                float rx = (-pitch * Mth.DEG_TO_RAD * NECK_LEVEL + Mth.clamp(pitchRate * NECK_PITCH_LEAD, -0.12F, 0.12F)
                        + Mth.sin(phase + 1.1F) * 0.02F) * air;
                getBone(NECK[i]).ifPresent(b -> {
                    b.setRotY(b.getRotY() + yaw);
                    b.setRotX(b.getRotX() + rx);
                });
            }
            float wave = 0.07F - 0.04F * fast;
            float freq = 0.11F + 0.09F * fast;
            for (int i = 0; i < TAIL.length; i++) {
                float k = 0.6F + i * 0.12F; // plus on va vers la pointe, plus ça bouge
                float bendY = -Mth.clamp(Mth.lerp(pt, dragon.tailTurnO[i], dragon.tailTurn[i]) * TAIL_TURN, -0.25F, 0.25F);
                float bendX = Mth.clamp(-Mth.lerp(pt, dragon.tailPitchO[i], dragon.tailPitch[i]) * TAIL_PITCH, -0.2F, 0.2F);
                float y = (bendY + wave * k * Mth.sin(t * freq - i * 0.75F)) * air;
                float x = (bendX + 0.03F * k * Mth.sin(t * freq * 0.8F - i * 0.6F + 1.3F)) * air;
                getBone(TAIL[i]).ifPresent(b -> {
                    b.setRotY(b.getRotY() + y);
                    b.setRotX(b.getRotX() + x);
                });
            }
            float swing = Mth.clamp(accel * LEG_SWING, -0.25F, 0.25F) + dive * 0.15F;
            for (int i = 0; i < THIGHS.length; i++) {
                float phase = t * 0.1F + i * 1.7F;
                float thigh = (swing + Mth.sin(phase) * 0.04F) * air;
                float shin = Mth.sin(phase - 0.8F) * 0.05F * air;
                getBone(THIGHS[i]).ifPresent(b -> b.setRotX(b.getRotX() + thigh));
                getBone(SHINS[i]).ifPresent(b -> b.setRotX(b.getRotX() + shin));
            }
        }

        /** Poses d'attaque provisoires : patte levée puis abattue (griffe), pattes avant levées (piétinement). */
        private void attackPose(Astrevore dragon, float pt) {
            int st = dragon.getState();
            float t = dragon.stateTime(pt);
            if (st == Astrevore.STATE_CLAW) {
                float hit = Astrevore.CLAW_HIT;
                float raise;
                if (t < hit) {
                    raise = smooth(t / hit) * 1.4F;
                } else if (t < hit + 3) {
                    raise = Mth.lerp((t - hit) / 3F, 1.4F, -0.4F);
                } else {
                    raise = Mth.lerp(smooth((t - hit - 3) / (Astrevore.CLAW_TICKS - hit - 3)), -0.4F, 0F);
                }
                int leg = dragon.isClawLeft() ? 0 : 1;
                float side = dragon.isClawLeft() ? 1F : -1F;
                float sweep = t < hit ? smooth(t / hit) * 0.4F : Mth.lerp(Math.min(1F, (t - hit) / 3F), 0.4F, -0.5F) * (1F - smooth((t - hit - 3) / 7F));
                getBone(THIGHS[leg]).ifPresent(b -> {
                    b.setRotX(b.getRotX() - raise);
                    b.setRotZ(b.getRotZ() + side * sweep);
                });
                getBone(SHINS[leg]).ifPresent(b -> b.setRotX(b.getRotX() + Math.max(0F, raise) * 0.7F));
            } else if (st == Astrevore.STATE_STOMP) {
                float k = Math.max(0F, rearAngle(dragon, pt)) / REAR_MAX;
                for (int leg = 0; leg < 2; leg++) {
                    getBone(THIGHS[leg]).ifPresent(b -> b.setRotX(b.getRotX() - 0.9F * k));
                    getBone(SHINS[leg]).ifPresent(b -> b.setRotX(b.getRotX() + 1.0F * k));
                }
            }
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

    }
}
