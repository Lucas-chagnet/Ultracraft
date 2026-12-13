package com.ultracraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.ultracraft.client.model.BbModel;
import com.ultracraft.client.model.TransformationModels;
import com.ultracraft.weapon.Cannonball;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Boulet du lance-roquette vert : modèle weapons/cannonball.bbmodel (centré sur 0,0,0) s'il existe,
 * sinon un petit bloc de charbon qui tourne.
 */
public class CannonballRenderer extends EntityRenderer<Cannonball> {
    private static final String MODEL = "cannonball";
    private static final ResourceLocation NO_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final ItemStack FALLBACK = new ItemStack(Items.COAL_BLOCK);
    /** Taille du bloc de remplacement (blocs). */
    private static final float FALLBACK_SIZE = 0.45F;

    public CannonballRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(Cannonball ball, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int packedLight) {
        poseStack.pushPose();
        poseStack.translate(0F, ball.getBbHeight() / 2F, 0F);
        float spin = (ball.tickCount + partialTick) * 20F;
        poseStack.mulPose(Axis.YP.rotationDegrees(spin));
        poseStack.mulPose(Axis.XP.rotationDegrees(spin * 0.7F));
        BbModel model = TransformationModels.weapon(MODEL);
        if (model != null) {
            poseStack.scale(1F / 16F, 1F / 16F, 1F / 16F);
            model.resetPose();
            model.render(poseStack, buffers.getBuffer(RenderType.entityCutoutNoCull(model.texture())),
                    packedLight, OverlayTexture.NO_OVERLAY);
        } else {
            poseStack.scale(FALLBACK_SIZE * 2F, FALLBACK_SIZE * 2F, FALLBACK_SIZE * 2F);
            Minecraft.getInstance().getItemRenderer().renderStatic(FALLBACK, ItemDisplayContext.FIXED,
                    packedLight, OverlayTexture.NO_OVERLAY, poseStack, buffers, ball.level(), ball.getId());
        }
        poseStack.popPose();
        super.render(ball, yaw, partialTick, poseStack, buffers, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(Cannonball ball) {
        BbModel model = TransformationModels.weapon(MODEL);
        return model != null ? model.texture() : NO_TEXTURE;
    }
}
