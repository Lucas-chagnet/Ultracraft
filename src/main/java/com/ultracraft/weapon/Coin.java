package com.ultracraft.weapon;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.ultracraft.network.LaserBeamPayload;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Pièce lancée par la variante Marksman du revolver. Elle passe à travers les ennemis ; une balle de
 * revolver qui la touche ricoche vers une autre pièce (dégâts augmentés) ou vers l'ennemi le plus proche.
 */
public class Coin extends ThrowableItemProjectile {
    /** Durée de vie (ticks) avant de disparaître. */
    private static final int LIFETIME = 100;
    /** Portée du ricochet (blocs). */
    private static final double RICOCHET_RANGE = 32;
    /** Dégâts multipliés à chaque ricochet vers l'ennemi, et à chaque pièce enchaînée. */
    private static final float ENEMY_MULTIPLIER = 2F;
    private static final float CHAIN_MULTIPLIER = 1.5F;

    /** Multiplicateur de dégâts gagné en parant la pièce. */
    public static final float PARRY_MULTIPLIER = 2F;
    /** Vitesse de la pièce renvoyée par un parry (blocs par tick). */
    private static final double PARRY_SPEED = 0.9;
    /** Le parry relance un peu la pièce vers le haut, pour qu'elle reste en l'air. */
    private static final double PARRY_LIFT = 0.25;

    private boolean hit;
    /** Puissance du ricochet de cette pièce (augmente à chaque parry). */
    private float power = 1F;

    public Coin(EntityType<? extends Coin> type, Level level) {
        super(type, level);
    }

    @Override
    protected Item getDefaultItem() {
        return Items.GOLD_NUGGET;
    }

    @Override
    protected double getDefaultGravity() {
        return 0.04;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) {
            if (tickCount > LIFETIME) {
                discard();
            } else if (power > 1F && level() instanceof ServerLevel level) {
                // pièce renforcée par un parry : traînée d'étincelles
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY(), getZ(), 2, 0.05, 0.05, 0.05, 0.02);
            }
        }
    }

    /** Ne touche aucune entité en vol (seulement les blocs). */
    @Override
    protected boolean canHitEntity(Entity target) {
        return false;
    }

    /** Les balles peuvent la viser et la toucher. */
    @Override
    public boolean isPickable() {
        return !hit;
    }

    @Override
    public float getPickRadius() {
        return 0.4F;
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (!level().isClientSide) {
            discard();
        }
    }

    /** Peut encore être parée (en vol, pas encore touchée). */
    public boolean canBeParried() {
        return isAlive() && !hit;
    }

    /**
     * Parée par un coup de poing : la pièce repart dans la direction du regard et son ricochet devient
     * plus puissant (cumulable).
     */
    public void parry(Vec3 look) {
        power *= PARRY_MULTIPLIER;
        tickCount = 0; // relance sa durée de vie
        setDeltaMovement(look.scale(PARRY_SPEED).add(0, PARRY_LIFT, 0));
        hasImpulse = true;
        if (level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY(), getZ(), 16, 0.15, 0.15, 0.15, 0.3);
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5F, 2F);
        }
    }

    /**
     * Touchée par une balle : ricochet vers la pièce la plus proche (si une autre est en vol), sinon vers
     * l'ennemi le plus proche visible.
     */
    public void ricochet(Entity shooter, float damage) {
        if (hit || !(level() instanceof ServerLevel level)) {
            return;
        }
        Set<Coin> used = new HashSet<>();
        Coin current = this;
        float dmg = damage;
        while (current != null) {
            current.hit = true;
            used.add(current);
            dmg *= current.power; // bonus des pièces parées
            Vec3 from = current.position();
            level.playSound(null, from.x, from.y, from.z, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS,
                    1F, 1.6F + 0.1F * used.size());
            level.sendParticles(ParticleTypes.FIREWORK, from.x, from.y, from.z, 6, 0.05, 0.05, 0.05, 0.1);
            current.discard();

            Coin next = nearestCoin(level, current, used);
            if (next != null) {
                beam(level, from, next.position());
                dmg *= CHAIN_MULTIPLIER;
                current = next;
                continue;
            }
            LivingEntity target = nearestTarget(level, current, shooter);
            if (target != null) {
                Vec3 to = target.getBoundingBox().getCenter();
                beam(level, from, to);
                target.hurt(level.damageSources().indirectMagic(current, shooter), dmg * ENEMY_MULTIPLIER);
                target.invulnerableTime = 0;
                level.sendParticles(ParticleTypes.CRIT, to.x, to.y, to.z, 12, 0.2, 0.3, 0.2, 0.3);
            } else {
                // personne à toucher : le ricochet part vers le haut
                beam(level, from, from.add(0, 16, 0));
            }
            current = null;
        }
    }

    private static Coin nearestCoin(ServerLevel level, Coin from, Set<Coin> used) {
        List<Coin> coins = level.getEntitiesOfClass(Coin.class, from.getBoundingBox().inflate(RICOCHET_RANGE),
                c -> c.isAlive() && !c.hit && !used.contains(c) && canSee(level, from, c.position()));
        return coins.stream().min(Comparator.comparingDouble(c -> c.distanceToSqr(from))).orElse(null);
    }

    /** Ennemi le plus proche (monstres d'abord, sinon toute créature sauf le tireur). */
    private static LivingEntity nearestTarget(ServerLevel level, Coin from, Entity shooter) {
        List<LivingEntity> all = level.getEntitiesOfClass(LivingEntity.class,
                from.getBoundingBox().inflate(RICOCHET_RANGE),
                e -> e.isAlive() && e != shooter && !e.isSpectator() && e.isPickable()
                        && from.distanceToSqr(e) <= RICOCHET_RANGE * RICOCHET_RANGE
                        && canSee(level, from, e.getBoundingBox().getCenter()));
        Comparator<LivingEntity> closest = Comparator.comparingDouble(e -> e.distanceToSqr(from));
        return all.stream().filter(e -> e instanceof Enemy).min(closest)
                .orElse(all.stream().min(closest).orElse(null));
    }

    private static boolean canSee(ServerLevel level, Entity from, Vec3 to) {
        return level.clip(new ClipContext(from.position(), to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                from)).getType() == HitResult.Type.MISS;
    }

    private static void beam(ServerLevel level, Vec3 from, Vec3 to) {
        PacketDistributor.sendToPlayersNear(level, null, from.x, from.y, from.z, 128, new LaserBeamPayload(from, to));
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128 * 128;
    }
}
