package com.monmod.transformation;

import com.monmod.MonMod;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Événements serveur liés aux transformations. */
@EventBusSubscriber(modid = MonMod.MODID)
public final class TransformationEvents {
    private TransformationEvents() {
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TransformationManager.reapply(player);
        }
    }

    @SubscribeEvent
    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        // À la mort la transformation est perdue : on prévient le client.
        if (event.getEntity() instanceof ServerPlayer player) {
            TransformationManager.reapply(player);
        }
    }

    /** Aura de particules autour du joueur transformé. */
    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 4 != 0) {
            return;
        }
        Transformation active = TransformationManager.getActive(player);
        if (active != null) {
            player.serverLevel().sendParticles(active.auraParticle(),
                    player.getX(), player.getY() + 0.9, player.getZ(),
                    3, 0.35, 0.6, 0.35, 0.01);
        }
    }
}
