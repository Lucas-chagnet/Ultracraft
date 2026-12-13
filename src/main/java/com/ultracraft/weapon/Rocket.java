package com.ultracraft.weapon;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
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

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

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
    /** Multiplicateur de l'explosion (augmente à chaque parry). */
    private float power = 1F;
    /** Parry : vitesse et puissance de l'explosion multipliées par ça. */
    public static final double PARRY_SPEED_MULTIPLIER = 1.5;
    public static final float PARRY_POWER_MULTIPLIER = 1.5F;
    /** Puissance max de l'explosion après plusieurs parry (multiplicateur). */
    private static final float MAX_POWER = 3F;
    /**
     * Client : orientation de la roquette (et de son passager), +Z = avant, +Y = dessus. Le dessus suit les
     * virages sans à-coup : après un demi-looping, la roquette (et V1) se retrouve sur le dos.
     */
    private Quaternionf orientation;
    private final Quaternionf orientationO = new Quaternionf();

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
        // même convention que Projectile.shoot (lacet 0 = +Z, tangage positif vers le haut), utilisée par le rendu
        // (rotateTowardsMovement de Minecraft en utilise une autre : le missile partait à l'envers)
        setYRot((float) (Math.atan2(v.x, v.z) * Mth.RAD_TO_DEG));
        setXRot((float) (Math.atan2(v.y, v.horizontalDistance()) * Mth.RAD_TO_DEG));
        if (level().isClientSide) {
            updateOrientation(v);
            // traînée de fumée et de feu
            level().addParticle(ParticleTypes.SMOKE, getX() - v.x * 0.5, getY() - v.y * 0.5, getZ() - v.z * 0.5, 0, 0, 0);
            level().addParticle(ParticleTypes.FLAME, getX() - v.x * 0.3, getY() - v.y * 0.3, getZ() - v.z * 0.3, 0, 0, 0);
        } else if (++flightTicks > LIFETIME) {
            explode();
        }
    }

    /** Client : fait tourner l'orientation vers la nouvelle direction en gardant le dessus le plus proche. */
    private void updateOrientation(Vec3 velocity) {
        Vector3f forward = new Vector3f((float) velocity.x, (float) velocity.y, (float) velocity.z).normalize();
        if (orientation == null) {
            orientation = facing(forward, new Vector3f(0F, 1F, 0F), new Vector3f(0F, 0F, -1F));
            orientationO.set(orientation);
            return;
        }
        orientationO.set(orientation);
        Vector3f up = orientation.transform(new Vector3f(0F, 1F, 0F));
        Vector3f back = orientation.transform(new Vector3f(0F, 0F, -1F));
        orientation = facing(forward, up, back);
    }

    /** Orientation qui regarde vers forward avec le dessus le plus proche de up (sinon de fallback). */
    private static Quaternionf facing(Vector3f forward, Vector3f up, Vector3f fallback) {
        Vector3f u = new Vector3f(up).sub(new Vector3f(forward).mul(up.dot(forward)));
        if (u.lengthSquared() < 1e-4F) {
            u = new Vector3f(fallback).sub(new Vector3f(forward).mul(fallback.dot(forward)));
        }
        u.normalize();
        Vector3f right = new Vector3f(u).cross(forward).normalize();
        u = new Vector3f(forward).cross(right);
        return new Quaternionf().setFromNormalized(new Matrix3f(right, u, forward));
    }

    /** Client : orientation à afficher (+Z = avant, +Y = dessus), interpolée entre deux ticks. */
    public Quaternionf renderOrientation(float partialTick) {
        if (orientation == null) {
            // pas encore bougé côté client : direction du tir
            float y = getYRot() * Mth.DEG_TO_RAD, x = getXRot() * Mth.DEG_TO_RAD;
            Vector3f forward = new Vector3f(Mth.sin(y) * Mth.cos(x), Mth.sin(x), Mth.cos(y) * Mth.cos(x));
            orientation = facing(forward, new Vector3f(0F, 1F, 0F), new Vector3f(0F, 0F, -1F));
            orientationO.set(orientation);
        }
        return new Quaternionf(orientationO).slerp(orientation, partialTick);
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
    /** Vrai si un joueur peut renvoyer cette roquette d'un coup de poing (pas celle sur laquelle il est monté). */
    public boolean canBeParriedBy(Player player) {
        return isAlive() && !exploded && !hasPassenger(player);
    }

    /**
     * Parry : la roquette repart vers où le joueur vise, plus vite et plus puissante. Figée, elle garde sa
     * nouvelle direction et part dès que le gel s'arrête.
     */
    public void parry(Player player, Vec3 look) {
        Vec3 current = frozenVelocity != null ? frozenVelocity : getDeltaMovement();
        double speed = Math.max(V1Weapons.ROCKET_SPEED, current.length()) * PARRY_SPEED_MULTIPLIER;
        Vec3 velocity = look.normalize().scale(speed);
        if (frozenVelocity != null) {
            frozenVelocity = velocity;
        } else {
            setDeltaMovement(velocity);
        }
        hasImpulse = true;
        setOwner(player);
        power = Math.min(MAX_POWER, power * PARRY_POWER_MULTIPLIER);
        flightTicks = 0;
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5F, 1.6F);
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.CRIT, getX(), getY(), getZ(), 14, 0.2, 0.2, 0.2, 0.4);
        }
    }

    public void explode() {
        if (exploded || level().isClientSide) {
            return;
        }
        exploded = true;
        level().explode(this, getX(), getY(), getZ(), V1Weapons.ROCKET_EXPLOSION_POWER * power, Level.ExplosionInteraction.NONE);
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
