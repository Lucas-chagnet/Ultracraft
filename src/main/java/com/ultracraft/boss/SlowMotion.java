package com.ultracraft.boss;

import com.ultracraft.Ultracraft;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.ServerTickRateManager;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Ralenti quand on casse la ligne droite à pleine vitesse sur l'Astrévore : le monde entier ralentit
 * (vitesse des ticks du serveur) puis revient doucement à la normale. Comme ça ralentit tout le serveur,
 * il ne se déclenche que si le cavalier est seul connecté.
 */
@EventBusSubscriber(modid = Ultracraft.MODID)
public final class SlowMotion {
    /** Vitesse du monde au plus fort du ralenti (normal : 20 ticks par seconde). */
    private static final float SLOW_RATE = 5F;
    /** Durée à pleine lenteur, puis du retour à la normale (ticks du serveur). */
    private static final int HOLD_TICKS = 8;
    private static final int RAMP_TICKS = 14;
    /** Délai minimum entre deux ralentis (en millisecondes, temps réel). */
    private static final long COOLDOWN_MS = 2500;

    private static int ticks = -1;
    private static float normalRate = 20F;
    private static long lastStart;

    private SlowMotion() {
    }

    public static void trigger(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null || !(player.getVehicle() instanceof Astrevore) || server.getPlayerCount() > 1
                || ticks >= 0 || System.currentTimeMillis() - lastStart < COOLDOWN_MS) {
            return;
        }
        ServerTickRateManager rates = server.tickRateManager();
        normalRate = rates.tickrate();
        lastStart = System.currentTimeMillis();
        ticks = 0;
        rates.setTickRate(SLOW_RATE);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, 2F, 0.5F);
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (ticks < 0) {
            return;
        }
        ticks++;
        ServerTickRateManager rates = event.getServer().tickRateManager();
        if (ticks <= HOLD_TICKS) {
            return;
        }
        float t = Math.min(1F, (ticks - HOLD_TICKS) / (float) RAMP_TICKS);
        rates.setTickRate(SLOW_RATE + (normalRate - SLOW_RATE) * t * t);
        if (t >= 1F) {
            rates.setTickRate(normalRate);
            ticks = -1;
        }
    }
}
