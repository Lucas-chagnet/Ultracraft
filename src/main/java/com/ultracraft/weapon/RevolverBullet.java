package com.ultracraft.weapon;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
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

/** Balle du revolver : très rapide, sans gravité, disparaît au premier impact. */
public class RevolverBullet extends Projectile {
    /** Durée de vie max (ticks) avant de disparaître. */
    private static final int LIFETIME = 40;

    public RevolverBullet(EntityType<? extends RevolverBullet> type, Level level) {
        super(type, level);
        noPhysics = true; // on gère nous-mêmes les collisions (raycast sur tout le trajet)
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public void tick() {
        super.tick();
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
            hitTargetOrDeflectSelf(hit);
        }
        if (isRemoved()) {
            return;
        }
        Vec3 v = getDeltaMovement();
        setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
        ProjectileUtil.rotateTowardsMovement(this, 1F);
        if (!level().isClientSide && tickCount > LIFETIME) {
            discard();
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (level().isClientSide) {
            return;
        }
        Entity owner = getOwner();
        DamageSource source = owner instanceof LivingEntity living
                ? damageSources().mobProjectile(this, living)
                : damageSources().magic();
        Entity target = result.getEntity();
        if (target instanceof Rocket rocket) {
            rocket.explode(); // une balle fait exploser la roquette en vol (ou figée)
            return;
        }
        if (target instanceof Cannonball ball) {
            ball.explode(); // et le boulet du lance-roquette vert
            return;
        }
        if (target instanceof Coin coin) {
            coin.ricochet(owner != null ? owner : this, V1Weapons.BULLET_DAMAGE); // ricochet vers un ennemi
            return;
        }
        target.hurt(source, V1Weapons.BULLET_DAMAGE);
        target.invulnerableTime = 0; // on peut enchaîner les balles
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (level() instanceof ServerLevel server) {
            Vec3 p = result.getLocation();
            server.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 6, 0.05, 0.05, 0.05, 0.2);
        }
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (!level().isClientSide) {
            discard();
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128 * 128;
    }
}
