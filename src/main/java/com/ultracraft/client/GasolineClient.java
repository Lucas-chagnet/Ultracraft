package com.ultracraft.client;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ultracraft.Ultracraft;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Taches d'essence posées sur les blocs (dessin textures/misc/gasoline_puddle.png), noircies en brûlant. */
@EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
public final class GasolineClient {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "textures/misc/gasoline_puddle.png");
    /** Taille d'une tache (blocs) et distance en dessous de laquelle deux taches n'en font qu'une. */
    private static final float SIZE = 1.3F;
    private static final double MERGE = 0.2;
    /** Dernières ticks : la tache s'efface. */
    private static final int FADE_TICKS = 40;

    private static final class Stain {
        final Vec3 pos;
        final Direction face;
        final float rotation;
        /** Petit décalage au-dessus du bloc, différent pour chaque tache (évite qu'elles se chevauchent mal). */
        final float lift;
        int ticks;
        boolean burning;

        Stain(Vec3 pos, Direction face, int ticks, boolean burning) {
            this.pos = pos;
            this.face = face;
            this.ticks = ticks;
            this.burning = burning;
            long seed = Double.doubleToLongBits(pos.x * 31 + pos.y * 17 + pos.z);
            rotation = (float) ((seed >>> 8) % 360) * (float) Math.PI / 180F;
            lift = 0.005F + ((seed >>> 20) % 16) * 0.0005F;
        }
    }

    private static final List<Stain> STAINS = new ArrayList<>();
    /** Sur une tache au sol, la vitesse horizontale est multipliée par ça à chaque tick (ça glisse et accélère). */
    private static final double OIL_BOOST = 1.35;
    /** Vitesse horizontale max sur l'essence (blocs par tick). */
    private static final double OIL_MAX_SPEED = 1.0;

    private GasolineClient() {
    }

    /** Message du serveur : nouvelle tache, ou mise à jour de celle qui est au même endroit. */
    public static void onPuddle(Vec3 pos, int face, int ticks, boolean burning) {
        Direction dir = Direction.from3DDataValue(face);
        for (Stain s : STAINS) {
            if (s.face == dir && s.pos.distanceToSqr(pos) < MERGE * MERGE) {
                s.ticks = ticks;
                s.burning = burning;
                return;
            }
        }
        if (STAINS.size() < 2500) {
            STAINS.add(new Stain(pos, dir, ticks, burning));
        }
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().level == null) {
            STAINS.clear();
            return;
        }
        if (Minecraft.getInstance().isPaused()) {
            return;
        }
        Iterator<Stain> it = STAINS.iterator();
        while (it.hasNext()) {
            if (--it.next().ticks <= 0) {
                it.remove();
            }
        }
    }

    /** Le joueur qui marche sur une tache d'essence au sol va beaucoup plus vite. */
    @SubscribeEvent
    static void onPlayerSpeed(ClientTickEvent.Pre event) {
        net.minecraft.client.player.LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || STAINS.isEmpty() || !player.onGround() || Minecraft.getInstance().isPaused()) {
            return;
        }
        Vec3 v = player.getDeltaMovement();
        double speed = Math.sqrt(v.x * v.x + v.z * v.z);
        if (speed < 0.02 || speed >= OIL_MAX_SPEED || !onOil(player.position())) {
            return;
        }
        double scale = Math.min(OIL_BOOST, OIL_MAX_SPEED / speed);
        player.setDeltaMovement(v.x * scale, v.y, v.z * scale);
    }

    /** Une tache d'essence au sol sous ce point ? */
    private static boolean onOil(Vec3 feet) {
        double reach = SIZE * 0.4;
        for (Stain s : STAINS) {
            if (s.face == Direction.UP && !s.burning && Math.abs(s.pos.y - feet.y) < 0.3
                    && (s.pos.x - feet.x) * (s.pos.x - feet.x) + (s.pos.z - feet.z) * (s.pos.z - feet.z) < reach * reach) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || STAINS.isEmpty()) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        RenderType type = RenderType.entityTranslucent(TEXTURE);
        VertexConsumer consumer = buffers.getBuffer(type);
        PoseStack poseStack = event.getPoseStack();
        PoseStack.Pose pose = poseStack.last();
        Matrix4f m = pose.pose();
        for (Stain s : STAINS) {
            if (s.pos.distanceToSqr(cam) > 64 * 64) {
                continue;
            }
            Vector3f n = s.face.step();
            // deux axes dans le plan de la face, tournés au hasard pour que les taches varient
            Vector3f a = Math.abs(n.y()) > 0.5F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
            Vector3f b = new Vector3f(n).cross(a).normalize();
            a = new Vector3f(b).cross(n).normalize();
            float cos = (float) Math.cos(s.rotation), sin = (float) Math.sin(s.rotation);
            Vector3f u = new Vector3f(a).mul(cos).add(new Vector3f(b).mul(sin)).mul(SIZE / 2F);
            Vector3f v = new Vector3f(b).mul(cos).sub(new Vector3f(a).mul(sin)).mul(SIZE / 2F);
            Vector3f c = new Vector3f((float) (s.pos.x - cam.x), (float) (s.pos.y - cam.y), (float) (s.pos.z - cam.z))
                    .add(new Vector3f(n).mul(s.lift));
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(s.pos.add(n.x() * 0.1, n.y() * 0.1, n.z() * 0.1)));
            float shade = s.burning ? 0.35F : 1F;
            float alpha = Math.min(1F, s.ticks / (float) FADE_TICKS);
            vertex(consumer, pose, m, new Vector3f(c).sub(u).sub(v), 0, 0, n, shade, alpha, light);
            vertex(consumer, pose, m, new Vector3f(c).sub(u).add(v), 0, 1, n, shade, alpha, light);
            vertex(consumer, pose, m, new Vector3f(c).add(u).add(v), 1, 1, n, shade, alpha, light);
            vertex(consumer, pose, m, new Vector3f(c).add(u).sub(v), 1, 0, n, shade, alpha, light);
        }
        buffers.endBatch(type);
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, Matrix4f m, Vector3f p, float uu, float vv,
                               Vector3f n, float shade, float alpha, int light) {
        consumer.addVertex(m, p.x(), p.y(), p.z())
                .setColor(shade, shade, shade, alpha)
                .setUv(uu, vv)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, n.x(), n.y(), n.z());
    }
}
