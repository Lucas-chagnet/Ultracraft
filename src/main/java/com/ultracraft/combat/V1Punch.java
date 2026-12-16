package com.ultracraft.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.ultracraft.Ultracraft;
import com.ultracraft.movement.V1Movement;
import com.ultracraft.network.ParryPayload;
import com.ultracraft.weapon.Coin;
import com.ultracraft.transformation.ModAttachments;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Coup de poing de V1 (côté serveur) : frappe l'ennemi en face, et renvoie les projectiles
 * proches dans la direction du regard (parry), ce qui soigne un peu.
 */
@EventBusSubscriber(modid = Ultracraft.MODID)
public final class V1Punch {
    /** Temps minimum entre deux coups, en ticks. */
    public static final int COOLDOWN_TICKS = 8;
    /** Portée du coup (blocs, depuis les yeux). */
    public static final double RANGE = 3.5;
    public static final float DAMAGE = 4F;
    public static final float KNOCKBACK = 0.8F;
    /** Portée du parry (blocs, depuis les yeux). */
    public static final double PARRY_RANGE = 3.5;
    /** Vitesse minimale d'un projectile renvoyé (blocs par tick). */
    public static final double PARRY_MIN_SPEED = 2.5;
    /** Les flèches renvoyées font ce multiple de leurs dégâts. */
    public static final double PARRY_DAMAGE_MULTIPLIER = 2;
    /** Vie rendue par projectile renvoyé. */
    public static final float PARRY_HEAL = 4F;

    /** Dernier coup de chaque joueur (tickCount), pour le temps de recharge. */
    private static final Map<UUID, Integer> LAST_PUNCH = new HashMap<>();

    private V1Punch() {
    }

    /** Le client demande un coup de poing. */
    public static void onPunch(ServerPlayer player) {
        if (!V1Movement.isV1(player.getData(ModAttachments.ACTIVE_TRANSFORMATION)) || player.isSpectator()) {
            return;
        }
        Integer last = LAST_PUNCH.get(player.getUUID());
        // un peu de tolérance : les ticks client et serveur ne tombent pas toujours pile
        if (last != null && player.tickCount - last < COOLDOWN_TICKS - 2 && player.tickCount >= last) {
            return;
        }
        LAST_PUNCH.put(player.getUUID(), player.tickCount);

        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();

        boolean parried = parry(player, level, eye, look);

        LivingEntity target = findTarget(player, eye, look);
        if (target != null) {
            target.hurt(player.damageSources().playerAttack(player), DAMAGE);
            float yaw = player.getYRot() * Mth.DEG_TO_RAD;
            target.knockback(KNOCKBACK, Mth.sin(yaw), -Mth.cos(yaw));
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1F, 1F);
        } else if (!parried) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.8F, 1.2F);
        }
    }

    /** Renvoie les projectiles devant le joueur. Renvoie vrai si au moins un a été renvoyé. */
    private static boolean parry(ServerPlayer player, ServerLevel level, Vec3 eye, Vec3 look) {
        AABB area = new AABB(eye, eye).inflate(PARRY_RANGE);
        boolean any = false;
        // Pièces du Marksman (même les siennes) : renvoyées devant, ricochet plus puissant
        boolean coins = false;
        for (Coin coin : level.getEntitiesOfClass(Coin.class, area, Coin::canBeParried)) {
            Vec3 to = coin.position().subtract(eye);
            double distance = to.length();
            if (distance > PARRY_RANGE || (distance > 0.5 && to.normalize().dot(look) < 0.3)) {
                continue;
            }
            coin.parry(look);
            coins = true;
        }
        // Roquettes (même les siennes et les figées) : renvoyées où l'on vise, plus rapides et plus puissantes
        for (com.ultracraft.weapon.Rocket rocket : level.getEntitiesOfClass(com.ultracraft.weapon.Rocket.class, area,
                r -> r.canBeParriedBy(player))) {
            Vec3 to = rocket.position().subtract(eye);
            double distance = to.length();
            if (distance > PARRY_RANGE || (distance > 0.5 && to.normalize().dot(look) < 0.3)) {
                continue;
            }
            rocket.parry(player, look);
            coins = true; // effets du parry, sans soin (c'est sa propre arme)
        }
        // Boulets du lance-roquette vert (même les siens) : renvoyés où l'on vise, plus rapides et plus forts
        for (com.ultracraft.weapon.Cannonball ball : level.getEntitiesOfClass(com.ultracraft.weapon.Cannonball.class, area,
                com.ultracraft.weapon.Cannonball::canBeParried)) {
            Vec3 to = ball.position().subtract(eye);
            double distance = to.length();
            if (distance > PARRY_RANGE || (distance > 0.5 && to.normalize().dot(look) < 0.3)) {
                continue;
            }
            ball.parry(player, look);
            coins = true; // effets du parry, sans soin (c'est sa propre arme)
        }
        // Astrévore qui fonce sur le joueur (charge ou piqué) : stoppé net et renvoyé, comme un projectile
        for (com.ultracraft.boss.Astrevore dragon : level.getEntitiesOfClass(com.ultracraft.boss.Astrevore.class,
                area.inflate(8), d -> d.canBeParriedBy(player))) {
            AABB box = dragon.getBoundingBox();
            Vec3 closest = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY),
                    Mth.clamp(eye.z, box.minZ, box.maxZ));
            Vec3 to = closest.subtract(eye);
            if (to.length() > PARRY_RANGE + 1 || (to.length() > 0.5 && to.normalize().dot(look) < 0.2)) {
                continue;
            }
            dragon.parry(player, look);
            any = true;
        }
        for (Projectile projectile : level.getEntitiesOfClass(Projectile.class, area,
                p -> p.isAlive() && !(p instanceof Coin) && !(p instanceof com.ultracraft.weapon.Rocket)
                        && !(p instanceof com.ultracraft.weapon.Cannonball) && p.getOwner() != player && p.getDeltaMovement().lengthSqr() > 0.01)) {
            Vec3 to = projectile.position().subtract(eye);
            double distance = to.length();
            if (distance > PARRY_RANGE || (distance > 0.5 && to.normalize().dot(look) < 0.3)) {
                continue; // trop loin, ou pas devant
            }
            double speed = Math.max(PARRY_MIN_SPEED, projectile.getDeltaMovement().length() * 2);
            projectile.deflect(ProjectileDeflection.AIM_DEFLECT, player, player, true);
            projectile.setDeltaMovement(look.scale(speed));
            projectile.hasImpulse = true;
            if (projectile instanceof AbstractArrow arrow) {
                arrow.setBaseDamage(arrow.getBaseDamage() * PARRY_DAMAGE_MULTIPLIER);
                arrow.setCritArrow(true);
            } else if (projectile instanceof AbstractHurtingProjectile hurting) {
                hurting.accelerationPower = Math.max(hurting.accelerationPower, 0.2);
            }
            level.sendParticles(ParticleTypes.CRIT, projectile.getX(), projectile.getY(), projectile.getZ(),
                    12, 0.2, 0.2, 0.2, 0.4);
            any = true;
        }
        if (coins && !any) {
            // parry d'une pièce : effets du parry, sans soin
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new ParryPayload(player.getId()));
            return true;
        }
        if (any) {
            player.heal(PARRY_HEAL);
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new ParryPayload(player.getId()));
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6F, 1.8F);
        }
        return any;
    }

    /** L'ennemi le plus proche devant le joueur, à portée et visible. */
    private static LivingEntity findTarget(ServerPlayer player, Vec3 eye, Vec3 look) {
        AABB area = player.getBoundingBox().expandTowards(look.scale(RANGE)).inflate(1.0);
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity entity : player.level().getEntitiesOfClass(LivingEntity.class, area,
                e -> e != player && e.isAlive() && e.isAttackable() && !e.isSpectator())) {
            AABB box = entity.getBoundingBox();
            Vec3 closest = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX),
                    Mth.clamp(eye.y, box.minY, box.maxY),
                    Mth.clamp(eye.z, box.minZ, box.maxZ));
            Vec3 to = closest.subtract(eye);
            double distance = to.length();
            if (distance > RANGE) {
                continue;
            }
            Vec3 toCenter = box.getCenter().subtract(eye).normalize();
            if (distance > 0.5 && toCenter.dot(look) < 0.6) {
                continue; // pas assez en face
            }
            if (!player.hasLineOfSight(entity)) {
                continue;
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                best = entity;
            }
        }
        return best;
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_PUNCH.remove(event.getEntity().getUUID());
    }
}
