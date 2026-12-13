package com.ultracraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.ultracraft.client.model.BbModel;
import com.ultracraft.client.model.TransformationModels;
import com.ultracraft.weapon.Rocket;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Roquette : modèle weapons/rocket.bbmodel (pointe vers -X dans le fichier) tourné dans le sens du vol. Tant que ce
 * fichier n'existe pas, une fusée de feu d'artifice la remplace.
 */
public class RocketRenderer extends EntityRenderer<Rocket> {
    private static final String MODEL = "rocket";
    /** Taille par rapport au fichier (1 = taille du fichier) : le missile est fait à l'échelle du lance-roquette. */
    private static final float SIZE = 5F;
    /** Centre du missile dans son fichier (pixels), mis sur le centre de l'entité. */
    private static final float[] CENTER = { -2.875F, 5.6F, 0.175F };
    private static final ResourceLocation NO_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final ItemStack FALLBACK = new ItemStack(Items.FIREWORK_ROCKET);

    public RocketRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(Rocket rocket, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int packedLight) {
        poseStack.pushPose();
        poseStack.translate(0F, rocket.getBbHeight() / 2F, 0F);
        // dans le sens du vol, dessus compris (gardé tel quel quand elle est figée)
        poseStack.mulPose(rocket.renderOrientation(partialTick));
        BbModel model = TransformationModels.weapon(MODEL);
        if (model != null) {
            float scale = SIZE / 16F;
            poseStack.mulPose(Axis.YP.rotationDegrees(90F)); // pointe (-X du fichier) vers l'avant (+Z)
            poseStack.scale(scale, scale, scale);
            poseStack.translate(-CENTER[0], -CENTER[1], -CENTER[2]);
            model.resetPose();
            model.render(poseStack, buffers.getBuffer(RenderType.entityCutoutNoCull(model.texture())),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        } else {
            // fusée de feu d'artifice couchée dans le sens du vol
            poseStack.mulPose(Axis.XP.rotationDegrees(90F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-45F));
            Minecraft.getInstance().getItemRenderer().renderStatic(FALLBACK, ItemDisplayContext.GROUND,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, poseStack, buffers, rocket.level(), rocket.getId());
        }
        poseStack.popPose();
        super.render(rocket, yaw, partialTick, poseStack, buffers, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(Rocket rocket) {
        BbModel model = TransformationModels.weapon(MODEL);
        return model != null ? model.texture() : NO_TEXTURE;
    }
}
