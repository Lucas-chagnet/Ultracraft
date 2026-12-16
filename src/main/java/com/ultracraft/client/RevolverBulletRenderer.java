package com.ultracraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ultracraft.Ultracraft;
import com.ultracraft.weapon.ModEntities;
import com.ultracraft.weapon.RevolverBullet;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Balle du revolver : une traînée lumineuse bleue dans le sens du mouvement. */
public class RevolverBulletRenderer extends EntityRenderer<RevolverBullet> {
    /** Longueur de la traînée (blocs). */
    private static final double TRAIL_LENGTH = 2.5;
    private static final ResourceLocation NO_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    public RevolverBulletRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(RevolverBullet bullet, float yaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int light) {
        Vec3 velocity = bullet.getDeltaMovement();
        if (velocity.lengthSqr() < 1e-6) {
            return;
        }
        // la traînée ne dépasse pas le point de départ (pas de traînée derrière le tireur)
        double length = Math.min(TRAIL_LENGTH, (bullet.tickCount + partialTick) * velocity.length());
        Vec3 dir = velocity.normalize();
        // position de la balle relative à la caméra (le poseStack est déjà à la position de la balle)
        Vec3 cam = entityRenderDispatcher.camera.getPosition();
        Vec3 pos = new Vec3(
                bullet.xo + (bullet.getX() - bullet.xo) * partialTick,
                bullet.yo + (bullet.getY() - bullet.yo) * partialTick,
                bullet.zo + (bullet.getZ() - bullet.zo) * partialTick);
        Vec3 offset = pos.subtract(cam);
        poseStack.pushPose();
        poseStack.translate(-offset.x, -offset.y, -offset.z); // repasse en coordonnées relatives à la caméra
        Vec3 head = offset;
        Vec3 tail = offset.subtract(dir.scale(length));
        VertexConsumer consumer = buffers.getBuffer(RenderType.lightning());
        WeaponClient.drawBeam(poseStack, consumer, tail, head, 0.12F, 0.25F, 0.55F, 1F, 0.7F);
        WeaponClient.drawBeam(poseStack, consumer, tail, head, 0.04F, 0.8F, 0.9F, 1F, 1F);
        poseStack.popPose();
        super.render(bullet, yaw, partialTick, poseStack, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(RevolverBullet bullet) {
        return NO_TEXTURE;
    }

    @EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
    static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(ModEntities.REVOLVER_BULLET.get(), RevolverBulletRenderer::new);
            // pièce du Marksman : son modèle Blockbench
            event.registerEntityRenderer(ModEntities.COIN.get(), CoinRenderer::new);
            event.registerEntityRenderer(ModEntities.ROCKET.get(), RocketRenderer::new);
            event.registerEntityRenderer(ModEntities.CANNONBALL.get(), CannonballRenderer::new);
            // essence : seulement ses gouttes (particules)
            event.registerEntityRenderer(ModEntities.GASOLINE.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
            // boss Astrévore (GeckoLib) et ses orbes (particules seulement)
            event.registerEntityRenderer(ModEntities.ASTREVORE.get(), AstrevoreRenderer::new);
            event.registerEntityRenderer(ModEntities.ASTREVORE_BOLT.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        }
    }
}
