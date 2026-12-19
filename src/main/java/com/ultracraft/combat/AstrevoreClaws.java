package com.ultracraft.combat;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import com.ultracraft.Ultracraft;
import com.ultracraft.network.ClawComboPayload;
import com.ultracraft.weapon.ModParticles;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Trois coups de griffe (clic droit avec les griffes d'Astrévore) : griffe droite, griffe gauche, puis les deux.
 * Le serveur frappe aux moments des coups de l'animation du joueur « 3_coups_de_griffe »
 * (assets/ultracraft/player_animations), que chaque client joue avec Player Animation Library.
 */
@EventBusSubscriber(modid = Ultracraft.MODID)
public final class AstrevoreClaws {
    /** Durée de l'animation (2,25 s) et attente avant de pouvoir recommencer. */
    public static final int COMBO_TICKS = 45;
    public static final int COOLDOWN_TICKS = 50;
    /** Moments des coups (ticks après le début), au milieu des balayages de l'animation. */
    static final int[] STRIKE_TICKS = { 5, 20, 37 };
    /** Dégâts : griffe droite, griffe gauche, puis les deux ensemble. */
    static final float[] STRIKE_DAMAGE = { 7F, 7F, 11F };
    /** Portée depuis les yeux (blocs), et cône devant le joueur (cosinus de l'angle maximal, ~65°). */
    static final double REACH = 3.2;
    private static final double CONE_COS = 0.42;
    /** Taille de la griffure par rapport à celle de l'Astrévore. */
    private static final double SLASH_SIZE = 0.42;

    /** Joueur en train de frapper -> tick du serveur au début de ses trois coups. */
    private static final Map<Player, Integer> COMBOS = new HashMap<>();

    private AstrevoreClaws() {
    }

    /** Lance les trois coups et l'animation chez tous les joueurs qui le voient. Faux s'il frappe déjà. */
    public static boolean startCombo(ServerPlayer player) {
        if (!beginCombo(player)) {
            return false;
        }
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new ClawComboPayload(player.getId(), true));
        return true;
    }

    /** Lance les trois coups côté serveur seulement (aussi utilisé par les GameTests, sans réseau). */
    static boolean beginCombo(Player player) {
        if (COMBOS.containsKey(player)) {
            return false;
        }
        COMBOS.put(player, player.getServer().getTickCount());
        return true;
    }

    public static boolean isStriking(Player player) {
        return COMBOS.containsKey(player);
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (COMBOS.isEmpty()) {
            return;
        }
        int now = event.getServer().getTickCount();
        Iterator<Map.Entry<Player, Integer>> it = COMBOS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Player, Integer> entry = it.next();
            Player player = entry.getKey();
            int elapsed = now - entry.getValue();
            if (player.isRemoved() || !player.isAlive() || !player.getMainHandItem().is(Ultracraft.ASTREVORE_CLAWS.get())) {
                // mort, parti ou griffes rangées : les coups s'arrêtent, l'animation aussi
                it.remove();
                if (!player.isRemoved()) {
                    PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new ClawComboPayload(player.getId(), false));
                }
                continue;
            }
            for (int i = 0; i < STRIKE_TICKS.length; i++) {
                if (elapsed == STRIKE_TICKS[i]) {
                    strike(player, i);
                }
            }
            if (elapsed >= COMBO_TICKS) {
                it.remove();
            }
        }
    }

    /**
     * Un coup : frappe tout ce qui est devant le joueur à portée de griffe, avec un bruit de balayage
     * et une griffure brûlante (celle de l'Astrévore, en plus petit). 0 = droite, 1 = gauche, 2 = les deux.
     */
    static void strike(Player player, int index) {
        ServerLevel level = (ServerLevel) player.level();
        Vec3 eye = player.getEyePosition();
        Vec3 forward = Vec3.directionFromRotation(0F, player.getYRot()); // devant, à plat
        Vec3 right = new Vec3(-forward.z, 0, forward.x);

        AABB area = player.getBoundingBox().inflate(REACH + 1, 1.5, REACH + 1);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, area,
                e -> e != player && e.isAlive() && !e.isAlliedTo(player) && !e.isPassengerOfSameVehicle(player))) {
            AABB box = target.getBoundingBox();
            Vec3 closest = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY),
                    Mth.clamp(eye.z, box.minZ, box.maxZ));
            Vec3 to = closest.subtract(eye);
            if (to.length() > REACH) {
                continue;
            }
            Vec3 flat = new Vec3(to.x, 0, to.z);
            if (flat.lengthSqr() > 0.36 && flat.normalize().dot(forward) < CONE_COS) {
                continue; // pas devant lui
            }
            if (!player.hasLineOfSight(target)) {
                continue;
            }
            if (target.hurt(player.damageSources().playerAttack(player), STRIKE_DAMAGE[index])) {
                target.knockback(index == 2 ? 0.6 : 0.3, -forward.x, -forward.z);
            }
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 1F, index == 2 ? 0.75F : 1.1F);
        Vec3 at = eye.add(forward.scale(1.5)).add(0, -0.35, 0);
        if (index != 1) {
            slash(level, at.add(right.scale(0.3)), forward, true);
        }
        if (index != 0) {
            slash(level, at.subtract(right.scale(0.3)), forward, false);
        }
    }

    /** Griffure de l'Astrévore (y de la vitesse : taille, négative pour la griffe droite, en miroir). */
    private static void slash(ServerLevel level, Vec3 at, Vec3 forward, boolean rightHand) {
        level.sendParticles(ModParticles.CLAW_SLASH.get(), at.x, at.y, at.z, 0,
                forward.x, rightHand ? -SLASH_SIZE : SLASH_SIZE, forward.z, 1.0);
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        COMBOS.remove(event.getEntity());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        COMBOS.clear();
    }
}
