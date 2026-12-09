package com.ultracraft.weapon;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

/**
 * Roquette du lance-roquette de V1 : vole tout droit sans gravité et explose au contact (sans casser
 * les blocs). Tant que son tireur maintient le clic droit, elle reste figée en l'air.
 */
public class Rocket extends Projectile {
    /** Durée de vie en vol (ticks, sans compter le temps figé). */
    private static final int LIFETIME = 400;

    /** Vitesse gardée pendant que la roquette est figée (null si elle vole). */
    private Vec3 frozenVelocity;
    private int flightTicks;
    private boolean exploded;

    public Rocket(EntityType<? extends Rocket> type, Level level) {
        super(type, level);
        noPhysics = true; // collisions gérées par un raycast sur tout le trajet
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) {
            boolean freeze = getOwner() != null && V1Weapons.isFreezing(getOwner());
            if (freeze && frozenVelocity == null) {
                frozenVelocity = getDeltaMovement();
                setDeltaMovement(Vec3.ZERO);
                hasImpulse = true;
            } else if (!freeze && frozenVelocity != null) {
                setDeltaMovement(frozenVelocity);
                frozenVelocity = null;
                hasImpulse = true;
            }
        }
        Vec3 v = getDeltaMovement();
        if (v.lengthSqr() < 1e-6) {
            // figée : juste un peu de givre
            if (level().isClientSide && tickCount % 3 == 0) {
                level().addParticle(ParticleTypes.SNOWFLAKE, getX(), getY(), getZ(), 0, 0, 0);
            }
            return;
        }
        if (!level().isClientSide && getFirstPassenger() instanceof Player rider) {
            v = steer(v, rider.getLookAngle());
        }
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
            hitTargetOrDeflectSelf(hit);
        }
        if (isRemoved()) {
            return;
        }
        setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
        ProjectileUtil.rotateTowardsMovement(this, 1F);
        if (level().isClientSide) {
            // traînée de fumée et de feu
            level().addParticle(ParticleTypes.SMOKE, getX() - v.x * 0.5, getY() - v.y * 0.5, getZ() - v.z * 0.5, 0, 0, 0);
            level().addParticle(ParticleTypes.FLAME, getX() - v.x * 0.3, getY() - v.y * 0.3, getZ() - v.z * 0.3, 0, 0, 0);
        } else if (++flightTicks > LIFETIME) {
            explode();
        }
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && !(target instanceof Coin) && !(target instanceof Rocket)
                && !hasPassenger(target);
    }

    /** Rotation max de la roquette par tick quand on la dirige (degrés). */
    private static final double STEER_DEGREES_PER_TICK = 5;

    /** Tourne la vitesse vers le regard du joueur monté dessus (même vitesse, virage limité). */
    private Vec3 steer(Vec3 velocity, Vec3 look) {
        double speed = velocity.length();
        Vec3 dir = velocity.scale(1 / speed);
        Vec3 target = look.normalize();
        double angle = Math.acos(Math.max(-1, Math.min(1, dir.dot(target))));
        if (angle < 1e-4) {
            return velocity;
        }
        double max = Math.toRadians(STEER_DEGREES_PER_TICK);
        Vec3 newDir;
        if (angle <= max) {
            newDir = target;
        } else {
            // interpolation sphérique : on tourne de « max » vers la cible
            double sin = Math.sin(angle);
            if (sin < 1e-4) {
                // demi-tour pile : on tourne autour de l'axe vertical
                newDir = dir.yRot((float) max);
            } else {
                newDir = dir.scale(Math.sin(angle - max) / sin).add(target.scale(Math.sin(max) / sin)).normalize();
            }
        }
        Vec3 result = newDir.scale(speed);
        setDeltaMovement(result);
        hasImpulse = true; // la nouvelle direction part chez les clients
        return result;
    }

    /** Distance (blocs) max pour monter sur une roquette avec la touche. */
    private static final double MOUNT_KEY_RANGE = 6;

    /** Touche de montée : descend de la roquette, sinon monte sur la plus proche à portée. */
    public static void toggleMount(Player player) {
        if (player.getVehicle() instanceof Rocket) {
            player.stopRiding();
            return;
        }
        if (player.isPassenger() || player.isSpectator() || !player.isAlive()) {
            return;
        }
        Rocket best = null;
        double bestDist = MOUNT_KEY_RANGE * MOUNT_KEY_RANGE;
        for (Rocket rocket : player.level().getEntitiesOfClass(Rocket.class, player.getBoundingBox().inflate(MOUNT_KEY_RANGE),
                r -> !r.exploded && !r.isVehicle())) {
            double d = rocket.distanceToSqr(player);
            if (d < bestDist) {
                bestDist = d;
                best = rocket;
            }
        }
        if (best != null) {
            player.startRiding(best, true);
            best.level().playSound(null, best.getX(), best.getY(), best.getZ(),
                    SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.6F, 1.2F);
        }
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().isEmpty() && passenger instanceof Player;
    }

    /** Le joueur se tient debout sur la roquette. */
    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity entity, EntityDimensions dimensions, float partialTick) {
        return new Vec3(0, dimensions.height(), 0);
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        explode();
    }

    /** Les balles du revolver peuvent toucher (et faire exploser) la roquette. */
    @Override
    public boolean isPickable() {
        return !exploded;
    }

    @Override
    public float getPickRadius() {
        return 0.3F;
    }

    /** Explose : dégâts et recul autour, sans casser les blocs. */
    public void explode() {
        if (exploded || level().isClientSide) {
            return;
        }
        exploded = true;
        level().explode(this, getX(), getY(), getZ(), V1Weapons.ROCKET_EXPLOSION_POWER, Level.ExplosionInteraction.NONE);
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.FLAME, getX(), getY(), getZ(), 20, 0.4, 0.4, 0.4, 0.1);
        }
        discard();
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128 * 128;
    }
}
