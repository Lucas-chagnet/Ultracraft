package com.ultracraft.movement;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.ultracraft.Ultracraft;
import com.ultracraft.network.DashStartPayload;
import com.ultracraft.network.SlideStatePayload;
import com.ultracraft.network.StaminaPayload;
import com.ultracraft.network.WallJumpStartPayload;
import com.ultracraft.transformation.ModAttachments;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Côté serveur des mouvements de V1 : endurance (qui fait foi), validation des dashs
 * et invulnérabilité pendant le dash. Le mouvement lui-même est fait par le client.
 */
@EventBusSubscriber(modid = Ultracraft.MODID)
public final class V1MovementServer {
    private static final class State {
        float stamina = V1Movement.STAMINA_MAX;
        int invulnerableTicks;
        boolean sliding;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();

    private V1MovementServer() {
    }

    private static boolean isV1(ServerPlayer player) {
        return V1Movement.isV1(player.getData(ModAttachments.ACTIVE_TRANSFORMATION));
    }

    private static State state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), k -> new State());
    }

    /** Le client demande un dash. */
    public static void onDash(ServerPlayer player) {
        if (!isV1(player)) {
            return;
        }
        State state = state(player);
        if (state.stamina >= V1Movement.DASH_COST) {
            state.stamina -= V1Movement.DASH_COST;
            state.invulnerableTicks = V1Movement.DASH_INVULNERABLE_TICKS;
            player.fallDistance = 0;
            // Les autres joueurs voient l'animation de dash
            PacketDistributor.sendToPlayersTrackingEntity(player, new DashStartPayload(player.getId()));
        }
        // Dans tous les cas on recale l'endurance du client sur celle du serveur
        PacketDistributor.sendToPlayer(player, new StaminaPayload(state.stamina));
    }

    /** Le client a fait un wall jump : on prévient les autres joueurs pour l'animation. */
    public static void onWallJump(ServerPlayer player) {
        if (isV1(player)) {
            player.fallDistance = 0;
            PacketDistributor.sendToPlayersTrackingEntity(player, new WallJumpStartPayload(player.getId()));
        }
    }

    /** Le client commence ou arrête de glisser : on prévient les autres joueurs pour l'animation. */
    public static void onSlide(ServerPlayer player, boolean sliding) {
        if (isV1(player) || !sliding) {
            state(player).sliding = sliding;
            PacketDistributor.sendToPlayersTrackingEntity(player, new SlideStatePayload(player.getId(), sliding));
        }
    }

    /** Comme dans Ultrakill, V1 ne prend pas de dégâts de chute. */
    @SubscribeEvent
    static void onFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isV1(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        State state = STATES.get(player.getUUID());
        if (state == null) {
            return;
        }
        if (state.invulnerableTicks > 0) {
            state.invulnerableTicks--;
        }
        if (!isV1(player)) {
            state.sliding = false;
        }
        if (state.sliding) {
            // Hitbox basse (comme en rampant) : on passe dans les trous d'un bloc de haut.
            // Une fois la glissade finie, Minecraft garde cette pose tant qu'on ne peut pas se relever.
            player.setPose(Pose.SWIMMING);
        }
        state.stamina = Math.min(V1Movement.STAMINA_MAX, state.stamina + V1Movement.STAMINA_REGEN_PER_TICK);
        if (!isV1(player) && state.invulnerableTicks == 0) {
            STATES.remove(player.getUUID());
        }
    }

    /** Invulnérable pendant le dash. */
    @SubscribeEvent
    static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            State state = STATES.get(player.getUUID());
            if (state != null && state.invulnerableTicks > 0) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }
}
