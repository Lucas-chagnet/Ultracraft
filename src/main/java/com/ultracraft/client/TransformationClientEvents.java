package com.ultracraft.client;

import com.ultracraft.Ultracraft;
import com.ultracraft.client.model.TransformationModels;
import com.ultracraft.transformation.Transformation;
import com.ultracraft.transformation.Transformations;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/** Événements côté client : touche, ouverture de la roue, affichage HUD. */
@EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
public final class TransformationClientEvents {
    private TransformationClientEvents() {
    }

    @SubscribeEvent
    static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(ModKeyMappings.TRANSFORMATION_WHEEL);
        event.register(ModKeyMappings.DASH);
        event.register(ModKeyMappings.SLIDE);
        event.register(ModKeyMappings.PUNCH);
        event.register(ModKeyMappings.MOUNT_ROCKET);
        event.register(ModKeyMappings.DRAGON_SHOOT);
    }

    /** Chargement des modèles .bbmodel des transformations. */
    @SubscribeEvent
    static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new TransformationModels());
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (ModKeyMappings.TRANSFORMATION_WHEEL.consumeClick()) {
            if (mc.screen == null && mc.player != null) {
                mc.setScreen(new TransformationWheelScreen());
            }
        }
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientTransformationData.clear();
    }

    /** Petit indicateur en haut à gauche quand on est transformé. */
    @SubscribeEvent
    static void registerHud(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "transformation_hud"),
                (graphics, deltaTracker) -> {
                    Minecraft mc = Minecraft.getInstance();
                    Transformation active = mc.player == null ? null : Transformations.get(ClientTransformationData.get(mc.player.getId()));
                    if (active == null || mc.options.hideGui) {
                        return;
                    }
                    graphics.drawString(mc.font,
                            Component.translatable("hud.ultracraft.transformation", active.displayName()),
                            6, 6, active.color() | 0xFF000000);
                });
    }
}
