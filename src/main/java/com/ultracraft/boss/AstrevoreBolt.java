package com.ultracraft.boss;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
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
 * Orbe d'énergie tiré par les ailes de l'Astrévore : il suit un peu sa cible au début, puis file droit
 * et explose au contact. On peut le renvoyer d'un parry (il touche alors le dragon).
 */
public class AstrevoreBolt extends Projectile {
    private static final int LIFETIME = 100;
    private static final int HOMING_TICKS = 25;
    private static final double HOMING = 0.06;
    private static final float DAMAGE = 9F;
    private static final float EXPLOSION = 1.6F;
    private static final DustParticleOptions CORE = new DustParticleOptions(new Vec3(1.0, 0.3, 0.1).toVector3f(), 1.6F);

    private LivingEntity target;

    public AstrevoreBolt(EntityType<? extends AstrevoreBolt> type, Level level) {
        super(type, level);
        noPhysics = true; // collisions par raycast sur tout le trajet
    }

    public void setTarget(LivingEntity target) {
        this.target = target;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 v = getDeltaMovement();
        if (!level().isClientSide && target != null && target.isAlive() && tickCount < HOMING_TICKS
                && getOwner() instanceof Astrevore) {
            Vec3 want = target.getEyePosition().subtract(position()).normalize().scale(v.length());
            v = v.add(want.subtract(v).scale(HOMING));
            setDeltaMovement(v);
            hasImpulse = true;
        }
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
            level().addParticle(CORE, getX(), getY(), getZ(), 0, 0, 0);
            level().addParticle(ParticleTypes.FLAME, getX(), getY(), getZ(), -v.x * 0.1, -v.y * 0.1, -v.z * 0.1);
            if (tickCount % 2 == 0) {
                level().addParticle(ParticleTypes.END_ROD, getX(), getY(), getZ(), 0, 0, 0);
            }
        } else if (tickCount > LIFETIME) {
            detonate();
        }
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        // l'orbe ne touche pas le dragon qui l'a tiré, mais le touche une fois renvoyé par un parry
        if (entity instanceof Astrevore && getOwner() instanceof Astrevore
                || getOwner() != null && (entity == getOwner().getVehicle() || entity.hasPassenger(getOwner()))) {
            return false;
        }
        return entity != getOwner() && entity.canBeHitByProjectile() && !(entity instanceof Projectile);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (!level().isClientSide) {
            result.getEntity().hurt(damageSources().indirectMagic(this, getOwner()), DAMAGE);
            detonate();
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (!level().isClientSide) {
            setPos(result.getLocation());
            detonate();
        }
    }

    private void detonate() {
        level().explode(this, getX(), getY(), getZ(), EXPLOSION, Level.ExplosionInteraction.NONE);
        discard();
    }
}
