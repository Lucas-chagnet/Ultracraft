package com.ultracraft.client;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ultracraft.Ultracraft;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/** Ennemis imbibés d'essence : dessinés de plus en plus noirs selon la quantité d'essence reçue. */
@EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
public final class SoakClient {
    /** Noirceur max (1 = tout noir) quand l'ennemi est complètement trempé. */
    private static final float MAX_DARKNESS = 0.85F;
    /** Vitesse à laquelle la couleur rejoint la quantité reçue (par tick), pour un changement en douceur. */
    private static final float SMOOTHING = 0.15F;

    /** Quantité d'essence annoncée par le serveur, et celle affichée (lissée). */
    private static final Map<Integer, Float> TARGET = new HashMap<>();
    private static final Map<Integer, Float> SHOWN = new HashMap<>();
    /** Évite de se rappeler soi-même quand on redessine l'ennemi avec les couleurs assombries. */
    private static boolean rendering;

    private SoakClient() {
    }

    public static void onSoak(int entityId, float amount) {
        if (amount <= 0F) {
            TARGET.remove(entityId);
        } else {
            TARGET.put(entityId, amount);
        }
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().level == null) {
            TARGET.clear();
            SHOWN.clear();
            return;
        }
        for (Integer id : TARGET.keySet()) {
            SHOWN.putIfAbsent(id, 0F);
        }
        SHOWN.replaceAll((id, shown) -> shown + (TARGET.getOrDefault(id, 0F) - shown) * SMOOTHING);
        SHOWN.values().removeIf(v -> v < 0.005F);
    }

    @SubscribeEvent
    @SuppressWarnings({ "unchecked", "rawtypes" })
    static void onRenderLiving(RenderLivingEvent.Pre event) {
        if (rendering) {
            return;
        }
        LivingEntity entity = event.getEntity();
        Float soak = SHOWN.get(entity.getId());
        if (soak == null) {
            return;
        }
        float brightness = 1F - MAX_DARKNESS * Math.min(1F, soak);
        MultiBufferSource source = event.getMultiBufferSource();
        MultiBufferSource darkened = type -> new Darken(source.getBuffer(type), brightness);
        event.setCanceled(true);
        rendering = true;
        try {
            ((net.minecraft.client.renderer.entity.LivingEntityRenderer) event.getRenderer()).render(entity,
                    net.minecraft.util.Mth.lerp(event.getPartialTick(), entity.yRotO, entity.getYRot()), event.getPartialTick(), event.getPoseStack(), darkened, event.getPackedLight());
        } finally {
            rendering = false;
        }
    }

    /** Multiplie la couleur de chaque sommet (assombrit), le reste passe tel quel. */
    private record Darken(VertexConsumer delegate, float factor) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            delegate.setColor(Math.round(r * factor), Math.round(g * factor), Math.round(b * factor), a);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            delegate.setNormal(x, y, z);
            return this;
        }
    }
}
