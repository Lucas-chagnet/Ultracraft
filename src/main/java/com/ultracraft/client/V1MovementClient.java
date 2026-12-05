package com.ultracraft.client;

import java.util.HashMap;
import java.util.Map;

import com.ultracraft.Ultracraft;
import com.ultracraft.movement.V1Movement;
import com.ultracraft.network.DashPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Mouvements de V1 côté client : le dash est fait ici (le client gère le déplacement de son joueur),
 * puis signalé au serveur qui retire l'endurance et rend invulnérable.
 */
@EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
public final class V1MovementClient {
    /** Endurance prédite côté client (recalée par le serveur après chaque dash). */
    private static float stamina = V1Movement.STAMINA_MAX;
    private static int dashTicks;
    private static double dashX;
    private static double dashZ;

    /** Début du dernier dash de chaque joueur (tickCount), pour l'animation. */
    private static final Map<Integer, Integer> DASH_START = new HashMap<>();

    private V1MovementClient() {
    }

    private static boolean isV1(Player player) {
        return V1Movement.isV1(ClientTransformationData.get(player.getId()));
    }

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (!(event.getEntity() instanceof LocalPlayer player) || player != mc.player) {
            return;
        }
        if (!isV1(player) || player.isSpectator()) {
            dashTicks = 0;
            stamina = V1Movement.STAMINA_MAX;
            while (ModKeyMappings.DASH.consumeClick()) {
                // touche ignorée quand on n'est pas V1
            }
            return;
        }

        while (ModKeyMappings.DASH.consumeClick()) {
            tryDash(player);
        }

        if (dashTicks > 0) {
            player.fallDistance = 0;
            if (player.input.jumping && player.onGround() && dashTicks < V1Movement.DASH_TICKS) {
                // Dash-jump : on garde un gros élan horizontal, le saut vanilla s'occupe de la hauteur
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(dashX * V1Movement.DASH_JUMP_SPEED, v.y, dashZ * V1Movement.DASH_JUMP_SPEED);
                dashTicks = 0;
            } else {
                dashTicks--;
                double speed = dashTicks > 0 ? V1Movement.DASH_SPEED : V1Movement.DASH_END_SPEED;
                player.setDeltaMovement(dashX * speed, 0, dashZ * speed); // pas de gravité pendant le dash
            }
        } else {
            stamina = Math.min(V1Movement.STAMINA_MAX, stamina + V1Movement.STAMINA_REGEN_PER_TICK);
        }
    }

    private static void tryDash(LocalPlayer player) {
        if (dashTicks > 0 || stamina < V1Movement.DASH_COST || player.isPassenger() || player.isFallFlying()) {
            return;
        }
        // Direction : celle des touches de déplacement, ou devant soi si on n'en appuie aucune
        float forward = player.input.forwardImpulse;
        float strafe = player.input.leftImpulse;
        if (Math.abs(forward) < 0.01F && Math.abs(strafe) < 0.01F) {
            forward = 1F;
        }
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        double x = strafe * Mth.cos(yaw) - forward * Mth.sin(yaw);
        double z = forward * Mth.cos(yaw) + strafe * Mth.sin(yaw);
        double length = Math.sqrt(x * x + z * z);
        dashX = x / length;
        dashZ = z / length;

        stamina -= V1Movement.DASH_COST;
        dashTicks = V1Movement.DASH_TICKS;
        DASH_START.put(player.getId(), player.tickCount);
        PacketDistributor.sendToServer(DashPayload.INSTANCE);
    }

    /** Le serveur recale notre endurance. */
    public static void setStamina(float value) {
        stamina = value;
    }

    /** Un autre joueur fait un dash : on lance son animation. */
    public static void onRemoteDash(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        Entity entity = mc.level == null ? null : mc.level.getEntity(entityId);
        if (entity != null) {
            DASH_START.put(entityId, entity.tickCount);
        }
    }

    /** Tick (tickCount du joueur) du début de son dernier dash, ou null si aucun. */
    public static Integer dashStartTick(Player player) {
        Integer start = DASH_START.get(player.getId());
        return start == null || start > player.tickCount ? null : start;
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        DASH_START.clear();
        dashTicks = 0;
        stamina = V1Movement.STAMINA_MAX;
    }

    /** Endurance actuelle (pour le HUD). */
    public static float stamina() {
        return stamina;
    }
}
