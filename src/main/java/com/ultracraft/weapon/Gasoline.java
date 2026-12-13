package com.ultracraft.weapon;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.ultracraft.Ultracraft;
import com.ultracraft.network.GasolinePuddlePayload;
import com.ultracraft.network.SoakPayload;

import net.minecraft.core.Direction;
import net.neoforged.neoforge.network.PacketDistributor;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Essence du lance-roquette rouge (Firestarter) : un jet qui imbibe les ennemis et laisse des flaques au sol.
 * Une explosion (une roquette) à côté met le feu à l'essence : les ennemis imbibés brûlent fort, les
 * flaques deviennent des zones de feu.
 */
@EventBusSubscriber(modid = Ultracraft.MODID)
public class Gasoline extends Projectile {
    private static final double GRAVITY = 0.05;
    private static final int LIFETIME = 30;
    /** Temps pendant lequel un ennemi reste imbibé, et durée d'une flaque (ticks). */
    private static final int SOAK_TICKS = 300;
    private static final int PUDDLE_TICKS = 600;
    /** Une flaque en feu brûle ce temps (ticks). */
    private static final int BURN_TICKS = 120;
    /** Rayon d'une flaque, et distance d'une explosion qui l'enflamme (blocs). */
    private static final double PUDDLE_RADIUS = 1.2;
    private static final double IGNITE_RANGE = 4.5;
    /** Deux flaques plus proches que ça n'en font qu'une (petit : beaucoup de taches au sol). */
    private static final double PUDDLE_MERGE = 0.2;
    /** Au sol, chaque goutte fait en plus ce nombre de petites flaques autour d'elle (éclaboussures). */
    private static final int EXTRA_PUDDLES = 2;
    private static final double EXTRA_SPREAD = 0.7;
    /** Ennemi imbibé qui s'enflamme : dégâts tout de suite et durée du feu (ticks). */
    private static final float IGNITE_DAMAGE = 6F;
    private static final int IGNITE_FIRE_TICKS = 200;
    private static final String SOAKED_TAG = "ultracraft_soaked_until";
    /** Quantité d'essence reçue (0 à 1) : l'ennemi devient de plus en plus noir. */
    private static final String AMOUNT_TAG = "ultracraft_soak_amount";
    private static final float AMOUNT_PER_HIT = 0.05F;

    /** Flaques d'essence par monde. */
    private static final Map<ResourceKey<Level>, List<Puddle>> PUDDLES = new HashMap<>();

    private static final class Puddle {
        final Vec3 pos;
        final Direction face;
        long expires;
        /** Tick de fin du feu, ou 0 si pas en feu. */
        long burningUntil;

        Puddle(Vec3 pos, Direction face, long expires) {
            this.pos = pos;
            this.face = face;
            this.expires = expires;
        }
    }

    /** Envoie la tache de la flaque aux joueurs proches (pour la dessiner). */
    private static void sendPuddle(ServerLevel level, Puddle p) {
        long now = level.getGameTime();
        boolean burning = p.burningUntil > now;
        int ticks = (int) Math.max(1, (burning ? p.burningUntil : p.expires) - now);
        PacketDistributor.sendToPlayersNear(level, null, p.pos.x, p.pos.y, p.pos.z, 96,
                new GasolinePuddlePayload(p.pos, p.face.get3DDataValue(), ticks, burning));
    }

    public Gasoline(EntityType<? extends Gasoline> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(getDeltaMovement().add(0, -GRAVITY, 0));
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
            hitTargetOrDeflectSelf(hit);
        }
        if (isRemoved()) {
            return;
        }
        Vec3 v = getDeltaMovement();
        setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
        if (level().isClientSide) {
            // traînée épaisse : plusieurs gouttes le long du trajet, qui s'écartent un peu
            for (int i = 0; i < 4; i++) {
                double f = i / 4.0;
                level().addParticle(ModParticles.GASOLINE_DROP.get(), getX() - v.x * f, getY() - v.y * f, getZ() - v.z * f,
                        v.x * 0.3 + (random.nextDouble() - 0.5) * 0.12, v.y * 0.3 + random.nextDouble() * 0.05,
                        v.z * 0.3 + (random.nextDouble() - 0.5) * 0.12);
            }
        } else if (tickCount > LIFETIME) {
            discard();
        }
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && target instanceof LivingEntity;
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (!level().isClientSide) {
            soak(result.getEntity());
            splash(result.getLocation());
            discard();
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (!level().isClientSide && level() instanceof ServerLevel server) {
            addPuddle(server, result.getLocation(), result.getDirection());
            if (result.getDirection() == Direction.UP) {
                // éclaboussures autour, seulement là où il y a un sol pour les porter
                for (int i = 0; i < EXTRA_PUDDLES; i++) {
                    Vec3 at = result.getLocation().add((random.nextDouble() - 0.5) * 2 * EXTRA_SPREAD, 0,
                            (random.nextDouble() - 0.5) * 2 * EXTRA_SPREAD);
                    net.minecraft.core.BlockPos below = net.minecraft.core.BlockPos.containing(at.x, at.y - 0.05, at.z);
                    if (server.getBlockState(below).isFaceSturdy(server, below, Direction.UP)
                            && server.getBlockState(below.above()).getCollisionShape(server, below.above()).isEmpty()) {
                        addPuddle(server, new Vec3(at.x, below.getY() + 1.0, at.z), Direction.UP);
                    }
                }
            }
            splash(result.getLocation());
            discard();
        }
    }

    /** Éclaboussure de gouttes à l'impact. */
    private void splash(Vec3 at) {
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ModParticles.GASOLINE_DROP.get(), at.x, at.y + 0.05, at.z, 6, 0.15, 0.05, 0.15, 0.12);
        }
    }

    /** L'ennemi est imbibé d'essence pour un moment. */
    private static void soak(Entity entity) {
        entity.getPersistentData().putLong(SOAKED_TAG, entity.level().getGameTime() + SOAK_TICKS);
        float before = entity.getPersistentData().getFloat(AMOUNT_TAG);
        float after = Math.min(1F, before + AMOUNT_PER_HIT);
        entity.getPersistentData().putFloat(AMOUNT_TAG, after);
        if (after != before) {
            sendAmount(entity, after);
        }
    }

    /** Plus d'essence sur l'ennemi (brûlée ou séchée) : il reprend sa couleur. */
    private static void dry(Entity entity) {
        entity.getPersistentData().remove(SOAKED_TAG);
        entity.getPersistentData().remove(AMOUNT_TAG);
        sendAmount(entity, 0F);
    }

    private static void sendAmount(Entity entity, float amount) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, new SoakPayload(entity.getId(), amount));
    }

    private static boolean isSoaked(Entity entity) {
        return entity.getPersistentData().getLong(SOAKED_TAG) > entity.level().getGameTime();
    }

    /** Nouvelle flaque, ou on rafraîchit celle qui est déjà là. */
    private static void addPuddle(ServerLevel level, Vec3 pos, Direction face) {
        List<Puddle> puddles = PUDDLES.computeIfAbsent(level.dimension(), k -> new ArrayList<>());
        long now = level.getGameTime();
        for (Puddle p : puddles) {
            if (p.face == face && p.pos.distanceToSqr(pos) < PUDDLE_MERGE * PUDDLE_MERGE) {
                if (p.burningUntil <= now) {
                    // on ne renvoie la tache que si elle a vraiment rajeuni (le jet en ajoute à chaque tick)
                    boolean resend = p.expires < now + PUDDLE_TICKS - 20;
                    p.expires = Math.max(p.expires, now + PUDDLE_TICKS);
                    if (resend) {
                        sendPuddle(level, p);
                    }
                }
                return;
            }
        }
        if (puddles.size() < 2000) {
            Puddle p = new Puddle(pos, face, now + PUDDLE_TICKS);
            puddles.add(p);
            sendPuddle(level, p);
        }
    }

    /** Une explosion met le feu à l'essence autour d'elle. */
    @SubscribeEvent
    static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Vec3 center = event.getExplosion().center();
        ignite(level, center, IGNITE_RANGE);
    }

    /** Enflamme les ennemis imbibés et les flaques à portée d'un point. */
    public static void ignite(ServerLevel level, Vec3 center, double range) {
        boolean any = false;
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(range),
                Gasoline::isSoaked)) {
            if (entity.position().distanceTo(center) > range) {
                continue;
            }
            dry(entity);
            entity.igniteForTicks(IGNITE_FIRE_TICKS);
            entity.invulnerableTime = 0;
            entity.hurt(level.damageSources().onFire(), IGNITE_DAMAGE);
            level.sendParticles(ParticleTypes.FLAME, entity.getX(), entity.getY(0.5), entity.getZ(), 30, 0.3, 0.6, 0.3, 0.05);
            any = true;
        }
        List<Puddle> puddles = PUDDLES.get(level.dimension());
        if (puddles != null) {
            long now = level.getGameTime();
            // le feu se propage de flaque en flaque
            boolean spread = true;
            List<Vec3> fires = new ArrayList<>();
            fires.add(center);
            while (spread) {
                spread = false;
                for (Puddle p : puddles) {
                    if (p.burningUntil > now) {
                        continue;
                    }
                    for (Vec3 fire : fires) {
                        double reach = fire == center ? range : PUDDLE_RADIUS * 2.2;
                        if (p.pos.distanceTo(fire) <= reach) {
                            p.burningUntil = now + BURN_TICKS;
                            p.expires = p.burningUntil;
                            sendPuddle(level, p);
                            fires.add(p.pos);
                            spread = true;
                            any = true;
                            break;
                        }
                    }
                }
            }
        }
        if (any) {
            level.playSound(null, center.x, center.y, center.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1F, 0.6F);
        }
    }

    /** Flaques : gouttes d'essence, et feu qui brûle ceux qui sont dedans. */
    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        List<Puddle> puddles = PUDDLES.get(level.dimension());
        if (puddles == null || puddles.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        Iterator<Puddle> it = puddles.iterator();
        while (it.hasNext()) {
            Puddle p = it.next();
            if (p.expires <= now) {
                it.remove();
                continue;
            }
            if (p.burningUntil > now) {
                if (now % 2 == 0) {
                    level.sendParticles(ParticleTypes.FLAME, p.pos.x, p.pos.y + 0.1, p.pos.z, 3, 0.5, 0.1, 0.5, 0.02);
                }
                for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class,
                        new AABB(p.pos, p.pos).inflate(PUDDLE_RADIUS, 1.5, PUDDLE_RADIUS))) {
                    entity.igniteForTicks(60);
                }
                if (p.burningUntil - now <= 1) {
                    it.remove(); // l'essence a brûlé
                }
            }
        }
    }

    /** Ennemis imbibés : gouttes d'essence ; s'ils prennent feu autrement, l'essence s'enflamme aussi. */
    @SubscribeEvent
    static void onEntityTick(EntityTickEvent.Post event) {
        Entity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level) || !(entity instanceof LivingEntity)
                || !entity.getPersistentData().contains(SOAKED_TAG)) {
            return;
        }
        if (!isSoaked(entity)) {
            dry(entity);
            return;
        }
        if (entity.isOnFire()) {
            ignite(level, entity.position(), 0.5);
            return;
        }
        if (entity.tickCount % 5 == 0) {
            level.sendParticles(ModParticles.GASOLINE_DROP.get(), entity.getX(), entity.getY(0.7), entity.getZ(),
                    2, 0.25, 0.3, 0.25, 0);
        }
    }
}
