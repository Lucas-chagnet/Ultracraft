package com.ultracraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.ultracraft.client.model.BbAnimation;
import com.ultracraft.client.model.BbModel;
import com.ultracraft.client.model.TransformationModels;
import com.ultracraft.weapon.Coin;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Pièce du Marksman : modèle weapons/piece.bbmodel, qui tourne sur elle-même avec son animation
 * et regarde dans le sens où elle vole.
 */
public class CoinRenderer extends EntityRenderer<Coin> {
    private static final String MODEL = "piece";
    private static final String SPIN_ANIMATION = "tuenpiece";
    /** Taille par rapport au fichier (1 = taille du fichier). */
    private static final float SIZE = 1.5F;
    private static final ResourceLocation NO_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    public CoinRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(Coin coin, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
                       int packedLight) {
        BbModel model = TransformationModels.weapon(MODEL);
        if (model == null) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(0F, coin.getBbHeight() / 2F, 0F);
        // le modèle regarde vers +Z : on le tourne vers sa direction de vol (à l'horizontale)
        Vec3 v = coin.getDeltaMovement();
        if (v.x * v.x + v.z * v.z > 1e-6) {
            poseStack.mulPose(Axis.YP.rotation((float) Math.atan2(v.x, v.z)));
        }
        float scale = SIZE / 16F;
        poseStack.scale(scale, scale, scale);
        model.resetPose();
        BbAnimation spin = model.animation(SPIN_ANIMATION);
        if (spin != null && spin.length() > 0F) {
            spin.apply(model, ((coin.tickCount + partialTick) / 20F) % spin.length(), 1F);
        }
        // toujours bien visible, même dans le noir
        model.render(poseStack, buffers.getBuffer(RenderType.entityCutoutNoCull(model.texture())),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
        super.render(coin, yaw, partialTick, poseStack, buffers, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(Coin coin) {
        BbModel model = TransformationModels.weapon(MODEL);
        return model != null ? model.texture() : NO_TEXTURE;
    }
}
