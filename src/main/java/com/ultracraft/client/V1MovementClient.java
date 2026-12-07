package com.ultracraft.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.ultracraft.Ultracraft;
import com.ultracraft.combat.V1Punch;
import com.ultracraft.movement.V1Movement;
import com.ultracraft.network.DashPayload;
import com.ultracraft.network.PunchPayload;
import com.ultracraft.network.SlidePayload;
import com.ultracraft.network.WallJumpPayload;
import com.ultracraft.weapon.V1Weapons;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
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
    /** Début du dernier wall jump de chaque joueur (tickCount), pour l'animation. */
    private static final Map<Integer, Integer> WALL_JUMP_START = new HashMap<>();
    /** Wall jumps faits depuis le dernier contact avec le sol. */
    private static int wallJumps;
    private static boolean wasJumping;
    /** Ticks avant de pouvoir redonner un coup de poing. */
    private static int punchCooldown;
    private static boolean sliding;
    private static double slideX;
    private static double slideZ;
    /** Autres joueurs en train de glisser (ids d'entité). */
    private static final Set<Integer> REMOTE_SLIDING = new HashSet<>();
    /** Dernière direction de glissade connue de chaque joueur (yaw en degrés). */
    private static final Map<Integer, Float> SLIDE_YAW = new HashMap<>();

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
            stopSlide(player);
            dashTicks = 0;
            stamina = V1Movement.STAMINA_MAX;
            while (ModKeyMappings.DASH.consumeClick() | ModKeyMappings.PUNCH.consumeClick()) {
                // touches ignorées quand on n'est pas V1
            }
            return;
        }

        while (ModKeyMappings.DASH.consumeClick()) {
            tryDash(player);
        }

        if (punchCooldown > 0) {
            punchCooldown--;
        }
        while (ModKeyMappings.PUNCH.consumeClick()) {
            tryPunch(player);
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

        slideMovement(player);
        wallMovement(player);
    }

    /**
     * Après le tick (où Minecraft choisit la pose debout / accroupi / rampant) : pendant la glissade
     * on force la pose rampante, dont la hitbox fait moins d'un bloc de haut. Le serveur fait pareil.
     */
    @SubscribeEvent
    static void onPlayerTickPost(PlayerTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (sliding && event.getEntity() == mc.player) {
            mc.player.setPose(Pose.SWIMMING);
        }
    }

    /** Glissade : touche maintenue au sol, vitesse constante dans une direction fixée au départ. */
    private static void slideMovement(LocalPlayer player) {
        boolean canSlide = ModKeyMappings.SLIDE.isDown() && dashTicks == 0
                && !player.getAbilities().flying && !player.isInWater() && !player.isInLava()
                && !player.isPassenger() && !player.isFallFlying();
        if (!sliding) {
            if (canSlide && player.onGround()) {
                startSlide(player);
            }
            return;
        }
        if (!canSlide || player.horizontalCollision) {
            stopSlide(player); // touche relâchée, dash, ou mur devant
            return;
        }
        Vec3 v = player.getDeltaMovement();
        if (player.input.jumping && player.onGround()) {
            // Slide-jump : gros élan horizontal, le saut vanilla s'occupe de la hauteur
            player.setDeltaMovement(slideX * V1Movement.SLIDE_JUMP_SPEED, v.y, slideZ * V1Movement.SLIDE_JUMP_SPEED);
            stopSlide(player);
        } else if (player.onGround()) {
            player.setDeltaMovement(slideX * V1Movement.SLIDE_SPEED, v.y, slideZ * V1Movement.SLIDE_SPEED);
        } else {
            stopSlide(player); // on quitte le sol (bord d'un bloc) : on garde l'élan sans glisser
        }
    }

    private static void startSlide(LocalPlayer player) {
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
        slideX = x / length;
        slideZ = z / length;
        sliding = true;
        PacketDistributor.sendToServer(new SlidePayload(true));
    }

    private static void stopSlide(LocalPlayer player) {
        if (sliding) {
            sliding = false;
            PacketDistributor.sendToServer(new SlidePayload(false));
        }
    }

    /** Un autre joueur commence ou arrête de glisser. */
    public static void onRemoteSlide(int entityId, boolean value) {
        if (value) {
            REMOTE_SLIDING.add(entityId);
        } else {
            REMOTE_SLIDING.remove(entityId);
        }
    }

    /**
     * Direction de la glissade de ce joueur (yaw en degrés), pour tourner le corps dans ce sens.
     * La dernière direction reste connue après l'arrêt, le temps du fondu. Null si jamais connue.
     */
    public static Float slideYaw(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            if (sliding) {
                SLIDE_YAW.put(player.getId(), (float) Math.toDegrees(Math.atan2(-slideX, slideZ)));
            }
        } else if (REMOTE_SLIDING.contains(player.getId())) {
            // Autres joueurs : direction de leur déplacement
            double dx = player.getX() - player.xo;
            double dz = player.getZ() - player.zo;
            if (dx * dx + dz * dz > 0.01) {
                SLIDE_YAW.put(player.getId(), (float) Math.toDegrees(Math.atan2(-dx, dz)));
            }
        }
        return SLIDE_YAW.get(player.getId());
    }

    /** Ce joueur glisse au sol (pour l'animation). */
    public static boolean isSliding(Player player) {
        Minecraft mc = Minecraft.getInstance();
        return player == mc.player ? sliding : REMOTE_SLIDING.contains(player.getId());
    }

    /** Wall jump (saut en l'air contre un mur) et glissade le long du mur. */
    private static void wallMovement(LocalPlayer player) {
        boolean jumping = player.input.jumping;
        boolean jumpPressed = jumping && !wasJumping;
        wasJumping = jumping;

        if (player.onGround()) {
            wallJumps = 0;
            return;
        }
        if (player.getAbilities().flying || player.isInWater() || player.isInLava() || player.onClimbable()
                || player.isPassenger() || player.isFallFlying()) {
            return;
        }
        Vec3 normal = V1Movement.wallNormal(player);
        if (normal == null) {
            return;
        }
        Vec3 v = player.getDeltaMovement();
        if (jumpPressed && wallJumps < V1Movement.WALL_JUMPS_MAX) {
            wallJumps++;
            dashTicks = 0; // un wall jump interrompt le dash
            // On s'éloigne du mur en gardant la vitesse parallèle au mur
            double along = v.x * -normal.z + v.z * normal.x;
            double x = normal.x * V1Movement.WALL_JUMP_PUSH + -normal.z * along;
            double z = normal.z * V1Movement.WALL_JUMP_PUSH + normal.x * along;
            player.setDeltaMovement(x, V1Movement.WALL_JUMP_UP, z);
            player.fallDistance = 0;
            WALL_JUMP_START.put(player.getId(), player.tickCount);
            PacketDistributor.sendToServer(WallJumpPayload.INSTANCE);
        } else if (v.y < -V1Movement.WALL_SLIDE_SPEED && pushingInto(player, normal)) {
            // Glissade : on avance vers le mur en tombant, la chute est freinée
            player.setDeltaMovement(v.x, -V1Movement.WALL_SLIDE_SPEED, v.z);
            player.fallDistance = 0;
        }
    }

    /** Le joueur appuie sur une touche de déplacement qui va vers le mur. */
    private static boolean pushingInto(LocalPlayer player, Vec3 normal) {
        float forward = player.input.forwardImpulse;
        float strafe = player.input.leftImpulse;
        if (Math.abs(forward) < 0.01F && Math.abs(strafe) < 0.01F) {
            return false;
        }
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        double x = strafe * Mth.cos(yaw) - forward * Mth.sin(yaw);
        double z = forward * Mth.cos(yaw) + strafe * Mth.sin(yaw);
        return x * normal.x + z * normal.z < 0;
    }

    /** Un autre joueur fait un wall jump : on lance son animation. */
    public static void onRemoteWallJump(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        Entity entity = mc.level == null ? null : mc.level.getEntity(entityId);
        if (entity != null) {
            WALL_JUMP_START.put(entityId, entity.tickCount);
        }
    }

    /** Tick du début du dernier wall jump de ce joueur, ou null si aucun. */
    public static Integer wallJumpStartTick(Player player) {
        Integer start = WALL_JUMP_START.get(player.getId());
        return start == null || start > player.tickCount ? null : start;
    }

    /** Ce joueur glisse le long d'un mur (pour l'animation) : en l'air, contre un mur, en train de descendre. */
    public static boolean isWallSliding(Player player) {
        return !player.onGround() && player.getY() < player.yo && V1Movement.wallNormal(player) != null;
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

    /**
     * Clic gauche (touche pour casser) main vide en V1 : coup de poing, sauf si on vise un bloc,
     * pour pouvoir toujours casser.
     */
    @SubscribeEvent
    static void onAttackKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!event.isAttack() || player == null || !isV1(player) || player.isSpectator()
                || WeaponClient.selected() != V1Weapons.NONE // arme sortie : le clic gauche tire
                || !player.getMainHandItem().isEmpty()
                || (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK)) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false); // tryPunch fait déjà le swing
        tryPunch(player);
    }

    /**
     * Coup de poing : le bras part tout de suite (swing, visible aussi par les autres joueurs),
     * le serveur s'occupe des dégâts et du parry.
     */
    private static void tryPunch(LocalPlayer player) {
        if (punchCooldown > 0) {
            return;
        }
        punchCooldown = V1Punch.COOLDOWN_TICKS;
        player.swing(InteractionHand.MAIN_HAND);
        PacketDistributor.sendToServer(PunchPayload.INSTANCE);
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
        WALL_JUMP_START.clear();
        REMOTE_SLIDING.clear();
        SLIDE_YAW.clear();
        sliding = false;
        wallJumps = 0;
        dashTicks = 0;
        stamina = V1Movement.STAMINA_MAX;
    }

    /** Endurance actuelle (pour le HUD). */
    public static float stamina() {
        return stamina;
    }
}
