package com.ultracraft.weapon;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.ultracraft.Ultracraft;
import com.ultracraft.movement.V1Movement;
import com.ultracraft.network.LaserBeamPayload;
import com.ultracraft.network.WeaponStatePayload;
import com.ultracraft.transformation.ModAttachments;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Armes de V1 (côté serveur). Elles font partie de la transformation : pas d'objet dans l'inventaire.
 * Pour l'instant : le revolver (balle très rapide au clic gauche, laser chargé au clic droit).
 */
@EventBusSubscriber(modid = Ultracraft.MODID)
public final class V1Weapons {
    public static final int NONE = 0;
    public static final int REVOLVER = 1;
    public static final int ROCKET_LAUNCHER = 2;
    /** Nombre d'armes (aucune comprise), pour la molette. */
    public static final int COUNT = 3;

    /** Lance-roquette : temps entre deux roquettes (ticks), vitesse (blocs par tick), puissance de l'explosion. */
    public static final int ROCKET_COOLDOWN_TICKS = 16;
    static final float ROCKET_SPEED = 1.1F;
    public static final float ROCKET_EXPLOSION_POWER = 2.2F;
    /** Gel des roquettes : jauge max (ticks de gel), et ticks pour regagner un tick de gel. */
    public static final int FREEZE_MAX_TICKS = 200;
    public static final int FREEZE_RECHARGE_RATE = 2;

    /** Variantes du lance-roquette (touche E pour changer) : bleu (gel), vert (boulet), rouge (essence). */
    public static final int ROCKET_FREEZEFRAME = 0;
    public static final int ROCKET_SRS = 1;
    public static final int ROCKET_FIRESTARTER = 2;
    public static final int ROCKET_VARIANTS = 3;

    /** Boulet (vert) : charge min et max (ticks), temps avant le suivant, vitesses (blocs par tick). */
    public static final int CANNON_MIN_CHARGE = 4;
    public static final int CANNON_CHARGE_TICKS = 20;
    public static final int CANNON_COOLDOWN_TICKS = 60;
    private static final double CANNON_MIN_SPEED = 0.8;
    public static final double CANNON_MAX_SPEED = 2.2;

    /** Essence (rouge) : la jauge (la même que le gel) se vide de ça par tick de jet, et vitesse du jet. */
    public static final int GAS_DRAIN = 4;
    /** Après avoir vidé la jauge, il faut qu'elle remonte à ça avant de pouvoir refiger / rearroser. */
    public static final int ALT_RESTART_ENERGY = 60;
    private static final double GAS_SPEED = 1.6;
    private static final double GAS_SPREAD = 0.07;
    /** Jets d'essence lancés à chaque tick : un vrai canon à essence. */
    private static final int GAS_PER_TICK = 4;

    /** Variantes du revolver (touche E pour changer). */
    public static final int REVOLVER_PIERCER = 0;
    public static final int REVOLVER_MARKSMAN = 1;
    public static final int REVOLVER_SHARPSHOOTER = 2;
    public static final int REVOLVER_VARIANTS = 3;

    /** 3e revolver : temps pour faire tourner le barillet à fond, et minimum pour tirer (ticks). */
    public static final int SPIN_TICKS = 30;
    public static final int SPIN_MIN_TICKS = 6;
    /** Rebonds sur les murs à pleine charge (au moins un dès le minimum). */
    public static final int SPIN_MAX_BOUNCES = 4;
    /** Temps entre deux tirs qui rebondissent (ticks). */
    public static final int SPIN_COOLDOWN_TICKS = 20;
    private static final double SPIN_RANGE = 48;
    private static final float SPIN_DAMAGE = 8F;

    /** Marksman : nombre max de pièces, temps pour en récupérer une (ticks), temps entre deux lancers. */
    public static final int MAX_COINS = 4;
    public static final int COIN_RECHARGE_TICKS = 40;
    public static final int COIN_THROW_COOLDOWN_TICKS = 4;
    /** Vitesse du lancer : vers l'avant et vers le haut (blocs par tick). */
    private static final double COIN_FORWARD_SPEED = 0.5;
    private static final double COIN_UP_SPEED = 0.55;

    /** Temps entre deux balles (ticks). */
    public static final int SHOOT_COOLDOWN_TICKS = 6;
    /** Vitesse de la balle (blocs par tick). */
    public static final float BULLET_SPEED = 5F;
    public static final float BULLET_DAMAGE = 4F;

    /** Temps à maintenir le clic droit pour charger le laser (ticks). */
    public static final int CHARGE_TICKS = 20;
    /** Temps entre deux lasers (ticks). */
    public static final int LASER_COOLDOWN_TICKS = 20;
    public static final double LASER_RANGE = 64;
    public static final float LASER_DAMAGE = 14F;

    private static final Map<UUID, Integer> WEAPON = new HashMap<>();
    private static final Map<UUID, Integer> VARIANT = new HashMap<>();
    private static final Map<UUID, Integer> LAST_SHOT = new HashMap<>();
    private static final Map<UUID, Integer> LAST_LASER = new HashMap<>();
    private static final Map<UUID, Integer> LAST_COIN = new HashMap<>();
    private static final Map<UUID, Integer> LAST_SPIN = new HashMap<>();
    private static final Map<UUID, Integer> LAST_ROCKET = new HashMap<>();
    private static final Map<UUID, Integer> LAST_CANNON = new HashMap<>();
    /** Joueurs qui figent leurs roquettes, et leur jauge de gel (en demi-ticks, voir FREEZE_RECHARGE_RATE). */
    private static final Map<UUID, Boolean> FREEZING = new HashMap<>();
    private static final Map<UUID, Integer> FREEZE_ENERGY = new HashMap<>();
    /** Pièces disponibles et tick de la dernière recharge. */
    private static final Map<UUID, int[]> COINS = new HashMap<>();

    private V1Weapons() {
    }

    private static boolean canUse(ServerPlayer player) {
        return V1Movement.isV1(player.getData(ModAttachments.ACTIVE_TRANSFORMATION)) && !player.isSpectator();
    }

    public static int weapon(ServerPlayer player) {
        return canUse(player) ? WEAPON.getOrDefault(player.getUUID(), NONE) : NONE;
    }

    /** Variante de l'arme choisie par le joueur. */
    public static int variant(ServerPlayer player) {
        return VARIANT.getOrDefault(player.getUUID(), 0);
    }

    /** Le client sort ou range une arme, ou change de variante. */
    public static void onSelect(ServerPlayer player, int weapon, int variant) {
        if (weapon < 0 || weapon >= COUNT || variant < 0 || variant >= Math.max(REVOLVER_VARIANTS, ROCKET_VARIANTS)
                || (!canUse(player) && weapon != NONE)) {
            return;
        }
        WEAPON.put(player.getUUID(), weapon);
        VARIANT.put(player.getUUID(), variant);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
                new WeaponStatePayload(player.getId(), weapon, variant));
    }

    /** Recharge passée ? (un peu de tolérance : les ticks client et serveur ne tombent pas pile) */
    private static boolean ready(Map<UUID, Integer> last, ServerPlayer player, int cooldown) {
        Integer t = last.get(player.getUUID());
        return t == null || player.tickCount < t || player.tickCount - t >= cooldown - 2;
    }

    /** Position du canon par rapport aux yeux (blocs) : devant, à droite, en dessous. */
    private static final double MUZZLE_FORWARD = 0.9;
    private static final double MUZZLE_RIGHT = 0.3;
    private static final double MUZZLE_DOWN = 0.2;
    /** Portée de la visée des balles (blocs) : point visé au centre de l'écran. */
    private static final double BULLET_AIM_RANGE = 128;
    /** En dessous de cette distance au canon (blocs), la balle part tout droit. */
    private static final double MIN_AIM_DISTANCE = 1.5;

    /** Pouce de la main libre, d'où partent les pièces : devant, à gauche (négatif = gauche), en dessous. */
    private static final double THUMB_FORWARD = 0.6;
    private static final double THUMB_RIGHT = -0.35;
    private static final double THUMB_DOWN = 0.25;

    /** Bout du canon du revolver (dans les yeux si un mur est entre les yeux et le canon). */
    static Vec3 muzzle(ServerPlayer player) {
        return fromEyes(player, MUZZLE_FORWARD, MUZZLE_RIGHT, MUZZLE_DOWN);
    }

    /** Pouce de la main libre (dans les yeux si un mur est entre les deux). */
    static Vec3 thumb(ServerPlayer player) {
        return fromEyes(player, THUMB_FORWARD, THUMB_RIGHT, THUMB_DOWN);
    }

    /** Point devant les yeux, décalé dans le repère du regard (ramené aux yeux si un mur est entre les deux). */
    private static Vec3 fromEyes(ServerPlayer player, double forward, double side, double down) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(look).normalize();
        Vec3 point = eye.add(look.scale(forward)).add(right.scale(side)).subtract(up.scale(down));
        HitResult wall = player.level().clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        return wall.getType() == HitResult.Type.MISS ? point : eye;
    }

    /** Point visé au centre de l'écran : premier bloc ou ennemi devant les yeux, sinon au bout de la portée. */
    private static Vec3 aimPoint(ServerPlayer player, double range) {
        Level level = player.level();
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(player.getLookAngle().scale(range));
        HitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) {
            to = block.getLocation();
        }
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(level, player, from, to,
                new AABB(from, to).inflate(1.0), e -> e.isPickable() && !e.isSpectator() && e.isAlive());
        if (entity == null) {
            return to;
        }
        // point touché sur la boîte de l'ennemi (getLocation() donne ses pieds)
        final Vec3 end = to;
        return entity.getEntity().getBoundingBox().clip(from, end).orElse(entity.getEntity().getBoundingBox().getCenter());
    }

    /** Clic gauche avec le lance-roquette : une roquette qui part du canon vers le point visé. */
    private static void fireRocket(ServerPlayer player) {
        if (!ready(LAST_ROCKET, player, ROCKET_COOLDOWN_TICKS)) {
            return;
        }
        LAST_ROCKET.put(player.getUUID(), player.tickCount);
        ServerLevel level = player.serverLevel();
        Rocket rocket = new Rocket(ModEntities.ROCKET.get(), level);
        rocket.setOwner(player);
        Vec3 muzzle = muzzle(player);
        Vec3 dir = aimPoint(player, BULLET_AIM_RANGE).subtract(muzzle);
        if (dir.lengthSqr() < MIN_AIM_DISTANCE * MIN_AIM_DISTANCE) {
            dir = player.getLookAngle();
        }
        rocket.setPos(muzzle.x, muzzle.y, muzzle.z);
        rocket.shoot(dir.x, dir.y, dir.z, ROCKET_SPEED, 0F);
        level.addFreshEntity(rocket);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.9F, 0.8F);
    }

    /** Le joueur fige ses roquettes en l'air ? */
    public static boolean isFreezing(Entity owner) {
        return owner instanceof ServerPlayer player && FREEZING.getOrDefault(player.getUUID(), false)
                && weapon(player) == ROCKET_LAUNCHER && variant(player) == ROCKET_FREEZEFRAME;
    }

    /** Le joueur projette de l'essence (lance-roquette rouge, clic droit maintenu) ? */
    public static boolean isSpraying(ServerPlayer player) {
        return FREEZING.getOrDefault(player.getUUID(), false)
                && weapon(player) == ROCKET_LAUNCHER && variant(player) == ROCKET_FIRESTARTER;
    }

    /** Un jet d'essence depuis le canon, un peu dispersé. */
    private static void spray(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 muzzle = muzzle(player);
        for (int i = 0; i < GAS_PER_TICK; i++) {
            Gasoline gas = new Gasoline(ModEntities.GASOLINE.get(), level);
            gas.setOwner(player);
            Vec3 dir = player.getLookAngle().add(
                    level.random.nextGaussian() * GAS_SPREAD, level.random.nextGaussian() * GAS_SPREAD,
                    level.random.nextGaussian() * GAS_SPREAD).normalize();
            double speed = GAS_SPEED * (0.8 + level.random.nextDouble() * 0.4);
            // un peu étalés le long du canon pour que le jet soit continu
            Vec3 start = muzzle.add(dir.scale(speed * i / GAS_PER_TICK));
            gas.setPos(start.x, start.y, start.z);
            gas.setDeltaMovement(dir.scale(speed).add(player.getDeltaMovement()));
            level.addFreshEntity(gas);
        }
        level.sendParticles(ModParticles.GASOLINE_DROP.get(), muzzle.x, muzzle.y, muzzle.z, 4, 0.05, 0.05, 0.05, 0.1);
        if (player.tickCount % 3 == 0) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS, 0.5F, 0.7F);
        }
    }

    /** Clic droit relâché avec le lance-roquette vert : boulet, plus rapide si la charge est longue. */
    public static void onCannonball(ServerPlayer player, int charge) {
        if (weapon(player) != ROCKET_LAUNCHER || variant(player) != ROCKET_SRS || charge < CANNON_MIN_CHARGE
                || !ready(LAST_CANNON, player, CANNON_COOLDOWN_TICKS)) {
            return;
        }
        LAST_CANNON.put(player.getUUID(), player.tickCount);
        ServerLevel level = player.serverLevel();
        float progress = Math.min(1F, charge / (float) CANNON_CHARGE_TICKS);
        Cannonball ball = new Cannonball(ModEntities.CANNONBALL.get(), level);
        ball.setOwner(player);
        Vec3 muzzle = muzzle(player);
        Vec3 dir = player.getLookAngle();
        ball.setPos(muzzle.x, muzzle.y, muzzle.z);
        ball.shoot(dir.x, dir.y, dir.z, (float) (CANNON_MIN_SPEED + (CANNON_MAX_SPEED - CANNON_MIN_SPEED) * progress), 0F);
        level.addFreshEntity(ball);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.PLAYERS, 1F, 0.5F);
    }

    /** Clic droit maintenu / relâché avec le lance-roquette : fige ou libère ses roquettes. */
    public static void onFreezeRockets(ServerPlayer player, boolean freezing) {
        boolean held = FREEZING.getOrDefault(player.getUUID(), false);
        if (freezing && !held && (weapon(player) != ROCKET_LAUNCHER || variant(player) == ROCKET_SRS
                || freezeEnergy(player) < ALT_RESTART_ENERGY)) {
            return;
        }
        boolean was = FREEZING.getOrDefault(player.getUUID(), false);
        FREEZING.put(player.getUUID(), freezing);
        if (was != freezing && variant(player) == ROCKET_FREEZEFRAME) {
            player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                    freezing ? SoundEvents.GLASS_PLACE : SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.5F,
                    freezing ? 1.6F : 1.8F);
        }
    }

    private static int freezeEnergy(ServerPlayer player) {
        return FREEZE_ENERGY.getOrDefault(player.getUUID(), FREEZE_MAX_TICKS * FREEZE_RECHARGE_RATE);
    }

    /** Jauge de gel : se vide pendant le gel, se recharge doucement sinon. */
    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        int max = FREEZE_MAX_TICKS * FREEZE_RECHARGE_RATE;
        int energy = freezeEnergy(player);
        boolean spraying = isSpraying(player) && energy > 0;
        if (isFreezing(player) || spraying) {
            energy = Math.max(0, energy - (spraying ? GAS_DRAIN : FREEZE_RECHARGE_RATE));
            if (spraying) {
                spray(player);
            }
            if (energy == 0) {
                FREEZING.put(id, false); // jauge vide : les roquettes repartent / plus d'essence
            }
        } else if (energy < max) {
            energy++;
        }
        if (energy == max) {
            FREEZE_ENERGY.remove(id);
        } else {
            FREEZE_ENERGY.put(id, energy);
        }
    }

    /** Clic gauche, arme sortie : une balle (revolver) ou une roquette (lance-roquette). */
    public static void onShoot(ServerPlayer player) {
        if (weapon(player) == ROCKET_LAUNCHER) {
            fireRocket(player);
            return;
        }
        if (weapon(player) != REVOLVER || !ready(LAST_SHOT, player, SHOOT_COOLDOWN_TICKS)) {
            return;
        }
        LAST_SHOT.put(player.getUUID(), player.tickCount);
        ServerLevel level = player.serverLevel();
        RevolverBullet bullet = new RevolverBullet(ModEntities.REVOLVER_BULLET.get(), level);
        bullet.setOwner(player);
        // la balle part du canon et file vers le point visé au centre de l'écran
        Vec3 muzzle = muzzle(player);
        Vec3 dir = aimPoint(player, BULLET_AIM_RANGE).subtract(muzzle);
        if (dir.lengthSqr() < MIN_AIM_DISTANCE * MIN_AIM_DISTANCE) {
            dir = player.getLookAngle(); // cible collée au joueur : tout droit
        }
        bullet.setPos(muzzle.x, muzzle.y, muzzle.z);
        bullet.shoot(dir.x, dir.y, dir.z, BULLET_SPEED, 0F);
        level.addFreshEntity(bullet);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 0.8F, 1.6F);
    }

    /** Clic droit relâché après la charge : laser qui traverse les ennemis, arrêté par les blocs. */
    public static void onChargedShot(ServerPlayer player) {
        if (weapon(player) != REVOLVER || !ready(LAST_LASER, player, LASER_COOLDOWN_TICKS)) {
            return;
        }
        LAST_LASER.put(player.getUUID(), player.tickCount);
        LAST_SHOT.put(player.getUUID(), player.tickCount);
        ServerLevel level = player.serverLevel();
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(player.getLookAngle().scale(LASER_RANGE));
        HitResult block = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) {
            to = block.getLocation();
        }

        // une pièce sur le trajet renvoie le laser (ricochet)
        Coin coin = coinOnPath(level, from, to);
        if (coin != null) {
            to = coin.position();
        }
        AABB area = new AABB(from, to).inflate(1.0);
        for (Entity entity : level.getEntities(player, area,
                e -> e instanceof LivingEntity && e.isAlive() && e.isPickable() && !e.isSpectator())) {
            if (entity.getBoundingBox().inflate(0.3).clip(from, to).isPresent()) {
                entity.hurt(level.damageSources().indirectMagic(player, player), LASER_DAMAGE);
                level.sendParticles(ParticleTypes.CRIT, entity.getX(), entity.getY(0.5), entity.getZ(),
                        10, 0.2, 0.3, 0.2, 0.3);
            }
        }
        detonateOnPath(level, from, to);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, to.x, to.y, to.z, 15, 0.1, 0.1, 0.1, 0.3);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 0.5F, 2F);
        // les dégâts partent des yeux (précis), le rayon visible part du canon
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new LaserBeamPayload(muzzle(player), to));
        if (coin != null) {
            coin.ricochet(player, LASER_DAMAGE);
        }
    }

    /** Nombre de rebonds pour une charge donnée (ticks de barillet). */
    public static int spinBounces(int charge) {
        float progress = Math.min(1F, charge / (float) SPIN_TICKS);
        return Math.max(1, Math.round(progress * SPIN_MAX_BOUNCES));
    }

    /**
     * Clic droit relâché avec le 3e revolver : tir instantané qui traverse les ennemis et rebondit sur
     * les murs (plus le barillet a tourné, plus il rebondit).
     */
    public static void onSpinShot(ServerPlayer player, int charge) {
        if (weapon(player) != REVOLVER || variant(player) != REVOLVER_SHARPSHOOTER || charge < SPIN_MIN_TICKS
                || !ready(LAST_SPIN, player, SPIN_COOLDOWN_TICKS)) {
            return;
        }
        LAST_SPIN.put(player.getUUID(), player.tickCount);
        LAST_SHOT.put(player.getUUID(), player.tickCount);
        ServerLevel level = player.serverLevel();
        int bounces = spinBounces(Math.min(charge, SPIN_TICKS));
        Vec3 pos = player.getEyePosition();
        Vec3 dir = player.getLookAngle();
        Vec3 beamFrom = muzzle(player); // le rayon visible part du canon, les dégâts des yeux
        for (int segment = 0; segment <= bounces; segment++) {
            Vec3 end = pos.add(dir.scale(SPIN_RANGE));
            BlockHitResult block = level.clip(new ClipContext(pos, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, player));
            boolean wall = block.getType() != HitResult.Type.MISS;
            Vec3 to = wall ? block.getLocation() : end;
            // une pièce sur le trajet renvoie le tir (ricochet), qui s'arrête là
            Coin coin = coinOnPath(level, pos, to);
            if (coin != null) {
                to = coin.position();
                wall = false;
            }
            final Vec3 a = pos, b = to;
            for (Entity entity : level.getEntities(player, new AABB(a, b).inflate(1.0),
                    e -> e instanceof LivingEntity && e.isAlive() && e.isPickable() && !e.isSpectator())) {
                if (entity.getBoundingBox().inflate(0.3).clip(a, b).isPresent()) {
                    entity.invulnerableTime = 0; // chaque rebond peut retoucher
                    entity.hurt(level.damageSources().indirectMagic(player, player), SPIN_DAMAGE);
                    level.sendParticles(ParticleTypes.CRIT, entity.getX(), entity.getY(0.5), entity.getZ(),
                            10, 0.2, 0.3, 0.2, 0.3);
                }
            }
            PacketDistributor.sendToPlayersNear(level, null, to.x, to.y, to.z, 128, new LaserBeamPayload(beamFrom, to));
            detonateOnPath(level, a, b);
            if (coin != null) {
                coin.ricochet(player, SPIN_DAMAGE);
                break;
            }
            if (!wall) {
                break;
            }
            // rebond : la direction est renvoyée par la face du bloc touchée
            Vec3 n = Vec3.atLowerCornerOf(block.getDirection().getNormal());
            dir = dir.subtract(n.scale(2 * dir.dot(n))).normalize();
            pos = to.add(n.scale(0.02));
            beamFrom = pos;
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, to.x, to.y, to.z, 12, 0.1, 0.1, 0.1, 0.3);
            if (segment < bounces) {
                level.playSound(null, to.x, to.y, to.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.4F, 2F);
            }
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 0.5F, 1.6F);
    }

    /** Un rayon (laser, tir qui rebondit) fait exploser les roquettes et les boulets qu'il traverse. */
    private static void detonateOnPath(ServerLevel level, Vec3 from, Vec3 to) {
        AABB area = new AABB(from, to).inflate(1.0);
        for (Rocket rocket : level.getEntitiesOfClass(Rocket.class, area, Rocket::isPickable)) {
            if (rocket.getBoundingBox().inflate(rocket.getPickRadius()).clip(from, to).isPresent()) {
                rocket.explode();
            }
        }
        for (Cannonball ball : level.getEntitiesOfClass(Cannonball.class, area, Cannonball::isPickable)) {
            if (ball.getBoundingBox().inflate(ball.getPickRadius()).clip(from, to).isPresent()) {
                ball.explode();
            }
        }
    }

    /** Pièce la plus proche touchée par un rayon entre deux points, ou null. */
    private static Coin coinOnPath(ServerLevel level, Vec3 from, Vec3 to) {
        Coin best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Coin coin : level.getEntitiesOfClass(Coin.class, new AABB(from, to).inflate(1.0), Coin::canBeParried)) {
            var hit = coin.getBoundingBox().inflate(coin.getPickRadius()).clip(from, to);
            if (hit.isPresent()) {
                double d = hit.get().distanceToSqr(from);
                if (d < bestDistance) {
                    bestDistance = d;
                    best = coin;
                }
            }
        }
        return best;
    }

    /** Pièces disponibles (rechargées avec le temps). */
    private static int[] coins(ServerPlayer player) {
        int[] c = COINS.computeIfAbsent(player.getUUID(), k -> new int[] { MAX_COINS, player.tickCount });
        if (c[0] >= MAX_COINS || player.tickCount < c[1]) {
            c[1] = player.tickCount;
        } else {
            int gained = (player.tickCount - c[1]) / COIN_RECHARGE_TICKS;
            if (gained > 0) {
                c[0] = Math.min(MAX_COINS, c[0] + gained);
                c[1] += gained * COIN_RECHARGE_TICKS;
            }
        }
        return c;
    }

    /** Clic droit avec la variante Marksman : lance une pièce en cloche devant soi. */
    public static void onThrowCoin(ServerPlayer player) {
        if (weapon(player) != REVOLVER || variant(player) != REVOLVER_MARKSMAN
                || !ready(LAST_COIN, player, COIN_THROW_COOLDOWN_TICKS)) {
            return;
        }
        int[] c = coins(player);
        if (c[0] <= 0) {
            return;
        }
        if (c[0] == MAX_COINS) {
            c[1] = player.tickCount; // la recharge commence au premier lancer
        }
        c[0]--;
        LAST_COIN.put(player.getUUID(), player.tickCount);
        ServerLevel level = player.serverLevel();
        Coin coin = new Coin(ModEntities.COIN.get(), level);
        coin.setOwner(player);
        Vec3 start = thumb(player); // la pièce part du pouce
        coin.setPos(start.x, start.y, start.z);
        Vec3 look = player.getLookAngle();
        coin.setDeltaMovement(look.scale(COIN_FORWARD_SPEED).add(0, COIN_UP_SPEED, 0)
                .add(player.getDeltaMovement().multiply(1, 0, 1)));
        level.addFreshEntity(coin);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.8F, 2F);
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        WEAPON.remove(id);
        VARIANT.remove(id);
        LAST_SHOT.remove(id);
        LAST_LASER.remove(id);
        LAST_COIN.remove(id);
        LAST_SPIN.remove(id);
        LAST_ROCKET.remove(id);
        LAST_CANNON.remove(id);
        FREEZING.remove(id);
        FREEZE_ENERGY.remove(id);
        COINS.remove(id);
    }

    /** Un joueur arrive en vue d'un autre : on lui dit quelle arme est sortie. */
    @SubscribeEvent
    static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer viewer) {
            int weapon = weapon(target);
            if (weapon != NONE) {
                PacketDistributor.sendToPlayer(viewer, new WeaponStatePayload(target.getId(), weapon, variant(target)));
            }
        }
    }
}
