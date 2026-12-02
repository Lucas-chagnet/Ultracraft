package com.monmod.client;

import com.monmod.MonMod;
import com.monmod.transformation.Transformation;
import com.monmod.transformation.Transformations;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/** Événements côté client : touche, ouverture de la roue, affichage HUD. */
@EventBusSubscriber(modid = MonMod.MODID, value = Dist.CLIENT)
public final class TransformationClientEvents {
    private TransformationClientEvents() {
    }

    @SubscribeEvent
    static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(ModKeyMappings.TRANSFORMATION_WHEEL);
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
        ClientTransformationData.setActive("");
    }

    /** Petit indicateur en haut à gauche quand on est transformé. */
    @SubscribeEvent
    static void registerHud(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(MonMod.MODID, "transformation_hud"),
                (graphics, deltaTracker) -> {
                    Minecraft mc = Minecraft.getInstance();
                    Transformation active = Transformations.get(ClientTransformationData.getActive());
                    if (active == null || mc.options.hideGui) {
                        return;
                    }
                    graphics.drawString(mc.font,
                            Component.translatable("hud.monmod.transformation", active.displayName()),
                            6, 6, active.color() | 0xFF000000);
                });
    }
}
