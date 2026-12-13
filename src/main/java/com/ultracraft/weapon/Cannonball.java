package com.ultracraft.weapon;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

/**
 * Boulet du lance-roquette vert (S.R.S.) : lourd, il retombe, frappe fort et projette les ennemis, puis
 * rebondit sur eux pour en toucher d'autres. Il se brise contre les blocs.
 */
public class Cannonball extends Projectile {
    private static final double GRAVITY = 0.04;
    private static final int LIFETIME = 200;
    /** Dégâts à vitesse max, et nombre d'ennemis touchés avant de se briser. */
    private static final float MAX_DAMAGE = 14F;
    private static final int MAX_HITS = 3;
    private static final float KNOCKBACK = 2.2F;
    /** Un même ennemi n'est pas retouché avant ce délai (ticks). */
    private static final int REHIT_TICKS = 10;

    private int hits;
    /** Multiplicateur des dégâts (augmente à chaque parry). */
    private float power = 1F;
    private static final double PARRY_SPEED_MULTIPLIER = 1.5;
    private static final float PARRY_POWER_MULTIPLIER = 1.5F;
    private static final float MAX_POWER = 3F;
    private final Map<Integer, Integer> lastHit = new HashMap<>();

    public Cannonball(EntityType<? extends Cannonball> type, Level level) {
        super(type, level);
        noPhysics = true; // collisions gérées par un raycast sur tout le trajet
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement().add(0, -GRAVITY, 0);
        setDeltaMovement(v);
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
            hitTargetOrDeflectSelf(hit);
        }
        if (isRemoved()) {
            return;
        }
        v = getDeltaMovement();
        setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
        if (level().isClientSide) {
            level().addParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), 0, 0, 0);
        } else if (tickCount > LIFETIME) {
            shatter();
        }
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        Integer last = lastHit.get(target.getId());
        return super.canHitEntity(target) && target instanceof LivingEntity
                && (last == null || tickCount - last >= REHIT_TICKS);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (level().isClientSide || !(result.getEntity() instanceof LivingEntity target)) {
            return;
        }
        Vec3 v = getDeltaMovement();
        float speed = (float) Math.min(1.0, v.length() / V1Weapons.CANNON_MAX_SPEED);
        target.invulnerableTime = 0;
        target.hurt(damageSources().thrown(this, getOwner()), MAX_DAMAGE * Math.max(0.4F, speed) * power);
        Vec3 push = new Vec3(v.x, 0, v.z);
        if (push.lengthSqr() > 1e-6) {
            push = push.normalize();
            target.knockback(KNOCKBACK, -push.x, -push.z);
        }
        target.setDeltaMovement(target.getDeltaMovement().add(0, 0.5, 0));
        target.hurtMarked = true;
        lastHit.put(target.getId(), tickCount);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.8F, 0.7F);
        ((ServerLevel) level()).sendParticles(ParticleTypes.CRIT, getX(), getY(), getZ(), 15, 0.3, 0.3, 0.3, 0.4);
        if (++hits >= MAX_HITS) {
            shatter();
            return;
        }
        // rebond : repart vers le haut, un peu en arrière
        setDeltaMovement(new Vec3(-v.x * 0.3, Math.max(0.45, Math.abs(v.y) * 0.5), -v.z * 0.3));
        hasImpulse = true;
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (!level().isClientSide) {
            setPos(result.getLocation());
            shatter();
        }
    }

    /** Puissance de l'explosion quand on tire sur le boulet (multipliée par les parry). */
    private static final float EXPLOSION_POWER = 2.6F;

    /** Les balles et les lasers du revolver peuvent le toucher (et le faire exploser). */
    @Override
    public boolean isPickable() {
        return isAlive();
    }

    @Override
    public float getPickRadius() {
        return 0.3F;
    }

    /** Touché par un tir : explose (sans casser les blocs). */
    public void explode() {
        if (level().isClientSide || !isAlive()) {
            return;
        }
        level().explode(this, getX(), getY(), getZ(), EXPLOSION_POWER * power, Level.ExplosionInteraction.NONE);
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.FLAME, getX(), getY(), getZ(), 20, 0.4, 0.4, 0.4, 0.1);
        }
        discard();
    }

    /** Vrai si un joueur peut renvoyer ce boulet d'un coup de poing. */
    public boolean canBeParried() {
        return isAlive();
    }

    /** Parry : le boulet repart où le joueur vise, plus vite et plus fort, et peut retoucher tout le monde. */
    public void parry(net.minecraft.world.entity.player.Player player, Vec3 look) {
        double speed = Math.max(V1Weapons.CANNON_MAX_SPEED * 0.6, getDeltaMovement().length()) * PARRY_SPEED_MULTIPLIER;
        setDeltaMovement(look.normalize().scale(speed));
        hasImpulse = true;
        setOwner(player);
        power = Math.min(MAX_POWER, power * PARRY_POWER_MULTIPLIER);
        hits = 0;
        lastHit.clear();
        tickCount = 0;
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6F, 1.4F);
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.CRIT, getX(), getY(), getZ(), 14, 0.2, 0.2, 0.2, 0.4);
        }
    }

    /** Se brise : éclats et bruit de pierre. */
    private void shatter() {
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY(), getZ(), 8, 0.2, 0.2, 0.2, 0.02);
            server.playSound(null, getX(), getY(), getZ(), SoundEvents.STONE_BREAK, SoundSource.PLAYERS, 1F, 0.6F);
        }
        discard();
    }
}
