package com.ultracraft.boss;

import com.ultracraft.Ultracraft;
import com.ultracraft.weapon.ModEntities;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * L'Astrévore : boss dragon-réacteur. Il tourne autour de sa cible en volant, fonce sur elle par
 * poussées de réacteurs, tire des orbes d'énergie depuis ses ailes et, surtout, monte très haut
 * pour retomber en piqué comme une étoile filante (une marque au sol prévient de l'impact).
 * Sous la moitié de sa vie il entre en rage : plus rapide, plus d'orbes, piqués plus fréquents.
 */
public class Astrevore extends Monster implements GeoEntity {
    // ------------------------------------------------------------------ états de combat
    public static final int STATE_IDLE = 0;
    public static final int STATE_HOVER = 1;
    public static final int STATE_DASH_WINDUP = 2;
    public static final int STATE_DASH = 3;
    public static final int STATE_SHOOT = 4;
    public static final int STATE_ASCEND = 5;
    public static final int STATE_MARK = 6;
    public static final int STATE_DIVE = 7;
    public static final int STATE_RECOVER = 8;

    private static final EntityDataAccessor<Integer> STATE =
            SynchedEntityData.defineId(Astrevore.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> FLYING =
            SynchedEntityData.defineId(Astrevore.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> ENRAGED =
            SynchedEntityData.defineId(Astrevore.class, EntityDataSerializers.BOOLEAN);

    // ------------------------------------------------------------------ réglages
    /** Taille du modèle en jeu (le modèle Blockbench fait ~4,5 blocs de long : ~12 blocs en jeu). */
    public static final float MODEL_SCALE = 2.8F;
    /** Hauteur (unités Blockbench) du point autour duquel tout le corps s'incline en vol. */
    public static final float PITCH_PIVOT = 12F;
    /** Selle : hauteur et avancée sur le dos (unités Blockbench). */
    private static final double SEAT_Y = 13.0;
    private static final double SEAT_Z = 0.0;
    private static final double HOVER_RADIUS = 18;
    private static final double HOVER_HEIGHT = 10;
    private static final double HOVER_SPEED = 0.75;
    private static final double DASH_SPEED = 2.2;
    private static final int DASH_WINDUP = 14;
    private static final int DASH_TICKS = 18;
    private static final float DASH_DAMAGE = 14F;
    private static final double ASCEND_HEIGHT = 38;
    private static final int MARK_TICKS = 30;
    private static final int MARK_LOCK = 10;
    private static final double DIVE_SPEED = 3.2;
    private static final float DIVE_EXPLOSION = 5F;
    private static final int RECOVER_TICKS = 40;
    private static final int DIVE_COOLDOWN = 260;

    private static final DustParticleOptions RED_DUST = new DustParticleOptions(new Vec3(1.0, 0.15, 0.05).toVector3f(), 2.0F);

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossEvent = (ServerBossEvent) new ServerBossEvent(
            getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10).setDarkenScreen(true);

    private int stateTicks;
    private int stateDuration;
    private int shotsLeft;
    private int diveCooldown = 120;
    private double orbitAngle;
    private Vec3 diveTarget;
    private Vec3 dashDir = Vec3.ZERO;
    private boolean dashHit;

    // ---- chevauchée
    /** Touches du cavalier (remplies côté client par AstrevoreClient) : monter, réacteurs à fond. */
    public boolean riderUp;
    public boolean riderBoost;
    /** Joueur qui l'a chevauché : il ne l'attaque plus et peut remonter dessus en survie. */
    private java.util.UUID ownerId;
    private int riderShotCooldown;
    /** Ticks passés en ligne droite (vol piloté, côté client du cavalier). */
    private int straightTicks;
    // physique du vol piloté (par tick)
    private static final double FLY_GRAVITY = 0.05;
    /** Vitesse à partir de laquelle les ailes portent tout son poids (vol à plat sans perdre d'altitude). */
    private static final double LIFT_SPEED = 0.7;
    private static final double THRUST = 0.045;
    private static final double BOOST_THRUST = 0.12;
    private static final double FLAP = 0.09;
    private static final double AIR_DRAG = 0.985;
    private static final double BRAKE_DRAG = 0.9;
    private static final double MAX_FLY_SPEED = 3.2;
    /** Vitesse de chute max quand il plane sans élan (ailes ouvertes). */
    private static final double GLIDE_FALL = 0.3;
    /** Virage : rapide à basse vitesse, large à pleine vitesse (degrés par tick). */
    private static final float TURN_SLOW = 9F;
    private static final float TURN_FAST = 5.5F;
    /**
     * Ligne droite : au-delà de STRAIGHT_KICK ticks en volant droit (en avançant), il prend un grand coup
     * d'accélération, puis plus il reste droit, plus il pousse fort et plus sa vitesse max monte.
     * Un virage ou un lâcher de Z fait vite retomber cet élan.
     */
    private static final float STRAIGHT_TURN = 2.5F;
    /** Virage doux pendant l'accélération : on garde l'élan acquis (sans le faire monter). */
    private static final float STRAIGHT_SOFT_TURN = 7F;
    private static final int STRAIGHT_KICK = 12;
    private static final double STRAIGHT_KICK_SPEED = 1.0;
    private static final int STRAIGHT_FULL = 120;
    private static final double STRAIGHT_THRUST_BONUS = 3.0;
    private static final double STRAIGHT_MAX_SPEED = 6.0;
    /**
     * Météorite : après METEOR_TICKS en ligne droite (5 s), l'avant du dragon s'embrase ; s'il percute un
     * bloc dans cet état, il explose (et casse les blocs) sans blesser ni lui ni son cavalier.
     */
    private static final int METEOR_TICKS = 100;
    private static final float METEOR_POWER = 5F;
    private static final float METEOR_POWER_PER_SPEED = 0.6F;
    /**
     * Plus il reste en météorite, plus elle grossit : boule de feu plus large et explosion plus forte.
     * Taille x1 au départ, +1 toutes les METEOR_GROW_TICKS, jusqu'à METEOR_MAX_SIZE.
     */
    private static final int METEOR_GROW_TICKS = 20;
    private static final float METEOR_MAX_SIZE = 50F;
    /** Puissance d'explosion gagnée par taille, et puissance max (une TNT fait 4). */
    private static final float METEOR_POWER_PER_SIZE = 2.5F;
    private static final float METEOR_MAX_POWER = 16F;
    /** Rayon du cratère creusé (blocs) : de base, gagné par taille, et max. */
    private static final double CRATER_BASE = 3;
    private static final double CRATER_PER_SIZE = 1.5;
    private static final int CRATER_MAX = 80;
    /** Avant du dragon (le museau), en unités Blockbench. */
    private static final double NOSE_Y = 10.0;
    private static final double NOSE_Z = 24.0;
    private long lastMeteorImpact;
    /** Inclinaison dans les virages : degrés de roulis par degré de virage par tick, et max. */
    private static final float BANK_FACTOR = 5F;
    private static final float MAX_BANK = 55F;
    private static final int RIDER_SHOT_COOLDOWN = 8;

    // ---- côté client : roulis (inclinaison sur le côté dans les virages), calculé chez chaque joueur
    public float roll;
    public float rollO;

    // ---- côté client : pattes posées sur le terrain (lissées entre les images)
    public final float[] legOffsets = new float[4];

    public Astrevore(EntityType<? extends Astrevore> type, Level level) {
        super(type, level);
        xpReward = 500;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 500)
                .add(Attributes.ARMOR, 10)
                .add(Attributes.ATTACK_DAMAGE, 12)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FLYING_SPEED, 0.8)
                .add(Attributes.FOLLOW_RANGE, 80)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.STEP_HEIGHT, 3.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STATE, STATE_IDLE);
        builder.define(FLYING, false);
        builder.define(ENRAGED, false);
    }

    @Override
    protected void registerGoals() {
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, false));
    }

    public int getState() {
        return entityData.get(STATE);
    }

    public boolean isFlying() {
        return entityData.get(FLYING);
    }

    public boolean isEnraged() {
        return entityData.get(ENRAGED);
    }

    private void setState(int state, int duration) {
        entityData.set(STATE, state);
        stateTicks = 0;
        stateDuration = duration;
    }

    // ------------------------------------------------------------------ IA (serveur)
    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        bossEvent.setProgress(getHealth() / getMaxHealth());
        bossEvent.setVisible(!isVehicle());
        if (riderShotCooldown > 0) {
            riderShotCooldown--;
        }
        if (getControllingPassenger() instanceof Player) {
            // chevauché : plus d'IA, le vol est piloté par le cavalier (calculé chez lui)
            setTarget(null);
            entityData.set(FLYING, !onGround());
            setNoGravity(false);
            if (getState() != STATE_IDLE) {
                setState(STATE_IDLE, 0);
            }
            return;
        }
        if (!isEnraged() && getHealth() < getMaxHealth() * 0.5F) {
            entityData.set(ENRAGED, true);
            playSound(SoundEvents.ENDER_DRAGON_GROWL, 6F, 0.8F);
            ((ServerLevel) level()).sendParticles(ParticleTypes.FLAME, getX(), getY() + 1.5, getZ(), 120, 2, 1.5, 2, 0.2);
        }
        if (diveCooldown > 0) {
            diveCooldown--;
        }
        stateTicks++;
        LivingEntity target = getTarget();
        if (target != null && ownerId != null && ownerId.equals(target.getUUID())) {
            target = null; // il ne s'en prend pas à son cavalier
        }
        boolean valid = target != null && target.isAlive() && !(target instanceof Player p && (p.isCreative() || p.isSpectator()));
        if (!valid) {
            setTarget(null);
            if (getState() != STATE_IDLE) {
                setState(STATE_IDLE, 0);
            }
            idleStep();
            return;
        }
        switch (getState()) {
            case STATE_IDLE -> {
                takeOff();
                setState(STATE_HOVER, hoverDuration());
            }
            case STATE_HOVER -> hoverStep(target);
            case STATE_DASH_WINDUP -> dashWindupStep(target);
            case STATE_DASH -> dashStep();
            case STATE_SHOOT -> shootStep(target);
            case STATE_ASCEND -> ascendStep(target);
            case STATE_MARK -> markStep(target);
            case STATE_DIVE -> diveStep();
            case STATE_RECOVER -> recoverStep();
            default -> setState(STATE_HOVER, hoverDuration());
        }
    }

    private int hoverDuration() {
        return (isEnraged() ? 25 : 45) + random.nextInt(30);
    }

    private double rage(double normal, double enraged) {
        return isEnraged() ? enraged : normal;
    }

    private void takeOff() {
        entityData.set(FLYING, true);
        setNoGravity(true);
        setDeltaMovement(getDeltaMovement().add(0, 0.6, 0));
        playSound(SoundEvents.ENDER_DRAGON_FLAP, 4F, 0.8F);
    }

    private void land() {
        entityData.set(FLYING, false);
        setNoGravity(false);
    }

    /** Sans cible : il redescend se poser et reste au sol. */
    private void idleStep() {
        if (isFlying()) {
            Vec3 v = getDeltaMovement();
            setDeltaMovement(v.x * 0.85, Math.max(v.y - 0.04, -0.4), v.z * 0.85);
            if (onGround()) {
                land();
            }
        }
        setXRot(0);
    }

    /** Tourne autour de la cible en hauteur, puis choisit une attaque. */
    private void hoverStep(LivingEntity target) {
        orbitAngle += rage(0.03, 0.05);
        double radius = HOVER_RADIUS + Math.sin(tickCount * 0.05) * 3;
        Vec3 wanted = target.position().add(Math.cos(orbitAngle) * radius, HOVER_HEIGHT + Math.sin(tickCount * 0.08) * 2,
                Math.sin(orbitAngle) * radius);
        steerTowards(wanted, rage(HOVER_SPEED, HOVER_SPEED * 1.35), 0.09);
        faceTowards(target.position().subtract(position()), 15F);
        if (stateTicks % 6 == 0) {
            playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.5F, 1.1F + random.nextFloat() * 0.2F);
        }
        if (stateTicks >= stateDuration) {
            chooseAttack(target);
        }
    }

    private void chooseAttack(LivingEntity target) {
        if (diveCooldown <= 0 && random.nextFloat() < rage(0.4, 0.6)) {
            playSound(SoundEvents.ENDER_DRAGON_GROWL, 5F, 1.2F);
            setState(STATE_ASCEND, 40);
            return;
        }
        if (random.nextBoolean()) {
            setState(STATE_DASH_WINDUP, DASH_WINDUP);
        } else {
            shotsLeft = isEnraged() ? 5 : 3;
            setState(STATE_SHOOT, shotsLeft * 10 + 10);
        }
    }

    /** Recule légèrement en chargeant ses réacteurs. */
    private void dashWindupStep(LivingEntity target) {
        Vec3 toTarget = target.getEyePosition().subtract(position());
        faceTowards(toTarget, 25F);
        setDeltaMovement(getDeltaMovement().scale(0.7).add(toTarget.normalize().scale(-0.05)));
        jetParticles(com.ultracraft.weapon.ModParticles.JET_FLAME.get(), 4, 0.05);
        if (stateTicks == 1) {
            playSound(SoundEvents.BLAZE_SHOOT, 4F, 0.5F);
        }
        if (stateTicks >= stateDuration) {
            dashDir = toTarget.normalize();
            dashHit = false;
            playSound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 6F, 0.5F);
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 2F, 1.6F);
            setState(STATE_DASH, DASH_TICKS);
        }
    }

    /** Poussée des réacteurs : traverse tout sur sa ligne et percute ce qu'il touche. */
    private void dashStep() {
        setDeltaMovement(dashDir.scale(rage(DASH_SPEED, DASH_SPEED * 1.2)));
        faceTowards(dashDir, 90F);
        jetParticles(com.ultracraft.weapon.ModParticles.JET_FLAME.get(), 6, 0.0);
        jetParticles(ParticleTypes.LARGE_SMOKE, 2, 0.0);
        if (!dashHit) {
            for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(1.5), e -> e != this && e.isAlive())) {
                e.hurt(damageSources().mobAttack(this), (float) rage(DASH_DAMAGE, DASH_DAMAGE * 1.3));
                e.knockback(3.0, -dashDir.x, -dashDir.z);
                e.setDeltaMovement(e.getDeltaMovement().add(0, 0.6, 0));
                e.hurtMarked = true;
                dashHit = true;
            }
        }
        if (stateTicks >= stateDuration || horizontalCollision || verticalCollision) {
            setDeltaMovement(getDeltaMovement().scale(0.3));
            setState(STATE_HOVER, hoverDuration());
        }
    }

    /** Orbes d'énergie tirés alternativement depuis chaque aile. */
    private void shootStep(LivingEntity target) {
        faceTowards(target.position().subtract(position()), 20F);
        setDeltaMovement(getDeltaMovement().scale(0.85));
        if (stateTicks > 8 && stateTicks % 10 == 0 && shotsLeft > 0) {
            shotsLeft--;
            Vec3 from = wingTip(shotsLeft % 2 == 0);
            AstrevoreBolt bolt = new AstrevoreBolt(ModEntities.ASTREVORE_BOLT.get(), level());
            bolt.setOwner(this);
            bolt.setPos(from);
            bolt.setTarget(target);
            Vec3 aim = target.getEyePosition().subtract(from).normalize();
            bolt.shoot(aim.x, aim.y, aim.z, (float) rage(0.9, 1.15), 2F);
            level().addFreshEntity(bolt);
            playSound(SoundEvents.BLAZE_SHOOT, 3F, 1.4F);
        }
        if (stateTicks >= stateDuration) {
            setState(STATE_HOVER, hoverDuration());
        }
    }

    /** Monte en flèche vers le ciel. */
    private void ascendStep(LivingEntity target) {
        double topY = target.getY() + ASCEND_HEIGHT;
        setDeltaMovement(getDeltaMovement().multiply(0.8, 0, 0.8).add(0, 1.4, 0));
        setXRot(-80F);
        jetParticles(com.ultracraft.weapon.ModParticles.JET_FLAME.get(), 8, 0.0);
        if (stateTicks == 1) {
            playSound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 8F, 0.4F);
        }
        if (getY() >= topY || stateTicks >= stateDuration) {
            setDeltaMovement(Vec3.ZERO);
            diveTarget = groundUnder(target.position());
            setState(STATE_MARK, MARK_TICKS);
        }
    }

    /** Là-haut : une marque rouge suit la cible au sol, puis se fige juste avant l'impact. */
    private void markStep(LivingEntity target) {
        setDeltaMovement(Vec3.ZERO);
        if (stateTicks < MARK_TICKS - MARK_LOCK) {
            diveTarget = groundUnder(target.position());
        } else if (stateTicks == MARK_TICKS - MARK_LOCK) {
            playSound(SoundEvents.BEACON_ACTIVATE, 4F, 2F);
            level().playSound(null, diveTarget.x, diveTarget.y, diveTarget.z, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 4F, 2F);
        }
        faceTowards(diveTarget.subtract(position()), 30F);
        setXRot(80F);
        ServerLevel server = (ServerLevel) level();
        double r = 3.5 * (1.0 - stateTicks / (double) MARK_TICKS) + 1.0;
        for (int i = 0; i < 16; i++) {
            double a = (Math.PI * 2 * i) / 16 + tickCount * 0.1;
            server.sendParticles(RED_DUST, diveTarget.x + Math.cos(a) * r, diveTarget.y + 0.1, diveTarget.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
        server.sendParticles(ParticleTypes.END_ROD, diveTarget.x, diveTarget.y + 0.2, diveTarget.z, 2, 0.1, 0.3, 0.1, 0.02);
        if (stateTicks >= stateDuration) {
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 6F, 0.5F);
            setState(STATE_DIVE, 80);
        }
    }

    /** Le piqué : fonce sur la marque et explose à l'impact. */
    private void diveStep() {
        Vec3 toMark = diveTarget.subtract(position());
        setDeltaMovement(toMark.normalize().scale(rage(DIVE_SPEED, DIVE_SPEED * 1.15)));
        faceTowards(toMark, 90F);
        jetParticles(com.ultracraft.weapon.ModParticles.JET_FLAME.get(), 10, 0.0);
        jetParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, 1, 0.0);
        if (toMark.length() < DIVE_SPEED + 1 || onGround() || verticalCollision || stateTicks >= stateDuration) {
            Vec3 at = toMark.length() < DIVE_SPEED + 1 ? diveTarget : position();
            setPos(at.x, at.y, at.z);
            setDeltaMovement(Vec3.ZERO);
            level().explode(this, at.x, at.y + 0.5, at.z, (float) rage(DIVE_EXPLOSION, DIVE_EXPLOSION * 1.25),
                    Level.ExplosionInteraction.NONE);
            ServerLevel server = (ServerLevel) level();
            for (int i = 0; i < 48; i++) {
                double a = (Math.PI * 2 * i) / 48;
                server.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.3, at.z, 0, Math.cos(a), 0.05, Math.sin(a), 0.8);
                server.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.3, at.z, 0, Math.cos(a), 0.1, Math.sin(a), 0.5);
            }
            server.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y + 1, at.z, 1, 0, 0, 0, 0);
            diveCooldown = (int) rage(DIVE_COOLDOWN, DIVE_COOLDOWN * 0.6);
            land();
            setXRot(0);
            setState(STATE_RECOVER, RECOVER_TICKS);
        }
    }

    /** Dégâts d'un parry de sa charge ou de son piqué, et vitesse à laquelle il est renvoyé. */
    private static final float PARRY_DAMAGE = 30F;
    private static final double PARRY_KNOCKBACK = 1.6;
    private static final int PARRY_STUN = 50;

    /** Il fonce sur ce joueur (charge de réacteurs ou piqué) : V1 peut le parry d'un coup de poing. */
    public boolean canBeParriedBy(Player player) {
        int state = getState();
        if (isVehicle() || (state != STATE_DASH && state != STATE_DIVE)) {
            return false;
        }
        Vec3 toPlayer = player.position().subtract(position());
        return getDeltaMovement().dot(toPlayer) > 0; // il vient vers lui
    }

    /** Parry : sa charge est stoppée net, il est renvoyé où vise le joueur, blessé et sonné un moment. */
    public void parry(Player player, Vec3 look) {
        dashHit = true;
        hurt(damageSources().playerAttack(player), PARRY_DAMAGE);
        setDeltaMovement(look.scale(PARRY_KNOCKBACK).add(0, 0.6, 0));
        hasImpulse = true;
        hurtMarked = true;
        entityData.set(FLYING, true);
        setNoGravity(true);
        setXRot(-30F);
        setState(STATE_HOVER, PARRY_STUN);
        ServerLevel server = (ServerLevel) level();
        Vec3 c = getBoundingBox().getCenter();
        server.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 60, 2, 1.5, 2, 0.8);
        server.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 4, 1.5, 1, 1.5, 0);
        playSound(SoundEvents.ANVIL_LAND, 4F, 0.6F);
        playSound(SoundEvents.ENDER_DRAGON_HURT, 5F, 0.8F);
    }

    /** Planté au sol après l'impact : c'est le moment de le frapper. */
    private void recoverStep() {
        setXRot(0);
        if (stateTicks >= stateDuration) {
            takeOff();
            setState(STATE_HOVER, hoverDuration());
        }
    }

    // ------------------------------------------------------------------ outils de mouvement
    private void steerTowards(Vec3 wanted, double maxSpeed, double accel) {
        Vec3 diff = wanted.subtract(position());
        Vec3 desired = diff.length() > maxSpeed ? diff.normalize().scale(maxSpeed) : diff;
        Vec3 v = getDeltaMovement();
        setDeltaMovement(v.add(desired.subtract(v).scale(accel * 2)));
    }

    /** Tourne le corps (et l'inclinaison) vers une direction, d'au plus maxTurn degrés par tick. */
    private void faceTowards(Vec3 dir, float maxTurn) {
        if (dir.lengthSqr() < 1e-6) {
            return;
        }
        float yaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90F;
        float pitch = (float) (-Mth.atan2(dir.y, Math.sqrt(dir.x * dir.x + dir.z * dir.z)) * Mth.RAD_TO_DEG);
        setYRot(Mth.approachDegrees(getYRot(), yaw, maxTurn));
        setXRot(Mth.approachDegrees(getXRot(), Mth.clamp(pitch, -85F, 85F), maxTurn));
        yBodyRot = getYRot();
        yHeadRot = getYRot();
    }

    private Vec3 groundUnder(Vec3 pos) {
        int y = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(pos.x), Mth.floor(pos.z));
        return new Vec3(pos.x, Math.min(y, pos.y + 1), pos.z);
    }

    /** Position du bout d'une aile (où sont les réacteurs) dans le monde. */
    public Vec3 wingTip(boolean left) {
        double side = (left ? 1 : -1) * 18.0 / 16.0 * MODEL_SCALE;
        double up = 17.0 / 16.0 * MODEL_SCALE;
        double back = -8.0 / 16.0 * MODEL_SCALE;
        float yaw = yBodyRot * Mth.DEG_TO_RAD;
        double cos = Mth.cos(yaw), sin = Mth.sin(yaw);
        return position().add(side * cos - back * sin, up, side * sin + back * cos);
    }

    /** Écart (unités Blockbench) des 3 réacteurs disposés en triangle autour de celui du bout de l'aile. */
    private static final double NOZZLE_RING = 2.5;

    /**
     * Les 4 réacteurs d'une aile : celui du bout de l'aile, et 3 autres en triangle autour (un au-dessus,
     * deux en dessous de chaque côté), dans le plan face à l'arrière.
     */
    public Vec3[] nozzles(boolean left) {
        Vec3 tip = wingTip(left);
        float yaw = yBodyRot * Mth.DEG_TO_RAD;
        Vec3 side = new Vec3(Mth.cos(yaw), 0, Mth.sin(yaw));
        double r = NOZZLE_RING / 16.0 * MODEL_SCALE;
        Vec3[] out = new Vec3[4];
        out[0] = tip;
        for (int i = 0; i < 3; i++) {
            double a = Math.PI / 2 + i * (Math.PI * 2 / 3); // 90°, 210°, 330°
            out[i + 1] = tip.add(side.scale(Math.cos(a) * r)).add(0, Math.sin(a) * r, 0);
        }
        return out;
    }

    private void jetParticles(net.minecraft.core.particles.ParticleOptions type, int count, double spread) {
        ServerLevel server = (ServerLevel) level();
        Vec3 back = getDeltaMovement().lengthSqr() > 1e-4 ? getDeltaMovement().normalize().scale(-0.3) : Vec3.ZERO;
        for (boolean left : new boolean[] { true, false }) {
            for (Vec3 p : nozzles(left)) {
                server.sendParticles(type, p.x, p.y, p.z, Math.max(1, count / 2), 0.1 + spread, 0.1 + spread, 0.1 + spread, 0.02);
                server.sendParticles(type, p.x, p.y, p.z, 0, back.x, back.y, back.z, 1.0);
            }
        }
    }

    // ------------------------------------------------------------------ mouvement / dégâts
    // ------------------------------------------------------------------ chevauchée
    @Override
    protected net.minecraft.world.InteractionResult mobInteract(Player player, net.minecraft.world.InteractionHand hand) {
        boolean allowed = player.isCreative() || player.getUUID().equals(ownerId);
        if (hand != net.minecraft.world.InteractionHand.MAIN_HAND || isVehicle() || player.isSecondaryUseActive()
                || !player.getItemInHand(hand).isEmpty() || !allowed) {
            return super.mobInteract(player, hand);
        }
        if (!level().isClientSide) {
            ownerId = player.getUUID();
            setTarget(null);
            player.startRiding(this);
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof Player player ? player : null;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            // il penche dans les virages, d'autant plus qu'il tourne vite
            rollO = roll;
            float turn = Mth.wrapDegrees(yBodyRot - yBodyRotO);
            float wanted = isFlying() ? Mth.clamp(turn * BANK_FACTOR, -MAX_BANK, MAX_BANK) : 0F;
            roll += (wanted - roll) * 0.15F;
            jetTrail();
            if (isMeteor() && getControllingPassenger() instanceof Player) {
                meteorEffect();
            }
        }
    }

    /**
     * Jet des réacteurs (côté client, pour tous les joueurs) : en vol, chaque aile crache des flammes vers
     * l'arrière ; plus il va vite, plus le jet est dense et long.
     */
    private void jetTrail() {
        if (!isFlying()) {
            return;
        }
        Vec3 v = getDeltaMovement();
        double speed = v.length();
        Vec3 back = Vec3.directionFromRotation(getXRot(), getYRot()).scale(-1);
        int count = 1 + (int) Math.min(5, speed * 2);
        double push = 0.35 + Math.min(1.2, speed * 0.4);
        for (boolean left : new boolean[] { true, false }) {
            for (Vec3 p : nozzles(left))
            for (int i = 0; i < count; i++) {
                double t = random.nextDouble(); // étale les flammes sur le trajet du tick (jet continu)
                level().addParticle(com.ultracraft.weapon.ModParticles.JET_FLAME.get(),
                        p.x - v.x * t, p.y - v.y * t, p.z - v.z * t,
                        v.x * 0.5 + back.x * push + (random.nextDouble() - 0.5) * 0.08,
                        v.y * 0.5 + back.y * push + (random.nextDouble() - 0.5) * 0.08,
                        v.z * 0.5 + back.z * push + (random.nextDouble() - 0.5) * 0.08);
            }
        }
    }

    public float getViewRoll(float partialTick) {
        return Mth.lerp(partialTick, rollO, roll);
    }

    /**
     * Le cavalier est assis sur le dos, entre les ailes, et suit l'inclinaison du corps (montée, piqué,
     * virages) exactement comme le rendu, pour ne jamais passer à travers le dragon.
     */
    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, net.minecraft.world.entity.EntityDimensions dimensions,
            float partialTick) {
        return modelPoint(0, SEAT_Y, SEAT_Z, partialTick);
    }

    /**
     * Point du modèle (unités Blockbench, x vers la gauche, z vers l'avant) en décalage monde depuis les
     * pieds du dragon, avec son inclinaison et son roulis exactement comme le rendu.
     */
    public Vec3 modelPoint(double mx, double my, double mz, float partialTick) {
        double unit = MODEL_SCALE / 16.0;
        double pivot = PITCH_PIVOT * unit;
        double x0 = mx * unit, y0 = my * unit - pivot, z = mz * unit;
        // même ordre que le rendu : roulis (axe avant) puis tangage (axe droite), autour du pivot
        float roll = getViewRoll(partialTick) * Mth.DEG_TO_RAD;
        double x = x0 * Mth.cos(roll) - y0 * Mth.sin(roll);
        double y = x0 * Mth.sin(roll) + y0 * Mth.cos(roll);
        float pitch = getViewXRot(partialTick) * Mth.DEG_TO_RAD;
        double cos = Mth.cos(pitch), sin = Mth.sin(pitch);
        return new Vec3(x, y * cos - z * sin + pivot, y * sin + z * cos).yRot(-yBodyRot * Mth.DEG_TO_RAD);
    }

    /** En météorite (cavalier lancé depuis 5 s en ligne droite) : l'avant est en feu. */
    public boolean isMeteor() {
        return straightTicks >= METEOR_TICKS;
    }

    /** Taille de la météorite : 1 au départ, grandit tant qu'il reste lancé (0 hors météorite). */
    public float meteorSize() {
        return isMeteor() ? Math.min(METEOR_MAX_SIZE, 1F + (straightTicks - METEOR_TICKS) / (float) METEOR_GROW_TICKS) : 0F;
    }

    /** Flammes de rentrée atmosphérique autour du museau (côté client du cavalier). */
    private void meteorEffect() {
        Vec3 nose = position().add(modelPoint(0, NOSE_Y, NOSE_Z, 1F));
        Vec3 v = getDeltaMovement();
        Vec3 fwd = Vec3.directionFromRotation(getXRot(), getYRot());
        Vec3 side = fwd.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 up = side.cross(fwd).normalize();
        float size = meteorSize();
        double r = 1.6 / 16.0 * MODEL_SCALE * 4 * (1 + (size - 1) * 0.5);
        int count = (int) Math.min(220, 14 * size);
        for (int i = 0; i < count; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            Vec3 out = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            Vec3 p = nose.add(out.scale(r * random.nextDouble())).add(fwd.scale(0.6));
            // la flamme épouse l'avant puis file le long du corps
            Vec3 vel = v.scale(0.85).add(out.scale(0.15)).add(fwd.scale(-0.35));
            level().addParticle(com.ultracraft.weapon.ModParticles.METEOR_PLASMA.get(), p.x, p.y, p.z, vel.x, vel.y, vel.z);
        }
        // braises arrachées qui retombent derrière
        for (int i = 0; i < 4; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            Vec3 out = side.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
            Vec3 vel = v.scale(0.6).add(out.scale(0.25 + random.nextDouble() * 0.2)).add(fwd.scale(-0.3));
            level().addParticle(com.ultracraft.weapon.ModParticles.METEOR_EMBER.get(), nose.x, nose.y, nose.z, vel.x, vel.y, vel.z);
        }
        // onde de choc devant le museau (il fend l'air)
        if (tickCount % 3 == 0) {
            Vec3 front = nose.add(fwd.scale(1.2 * size));
            level().addParticle(com.ultracraft.weapon.ModParticles.METEOR_RING.get(), front.x, front.y, front.z, v.x, v.y, v.z);
        }
        level().addParticle(ParticleTypes.LARGE_SMOKE, nose.x, nose.y, nose.z, v.x * 0.5, v.y * 0.5, v.z * 0.5);
        if (tickCount % 6 == 0) {
            level().playLocalSound(getX(), getY(), getZ(), SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 2F, 0.5F, false);
        }
    }

    /** Impact de la météorite (serveur) : explosion qui casse les blocs, sans toucher au dragon ni au cavalier. */
    public void meteorImpact(Player rider, Vec3 at, float speed, float size) {
        long now = level().getGameTime();
        if (now - lastMeteorImpact < 10 || at.distanceTo(position()) > 16) {
            return;
        }
        lastMeteorImpact = now;
        size = Mth.clamp(size, 1F, METEOR_MAX_SIZE);
        float power = Math.min(METEOR_MAX_POWER, METEOR_POWER + Math.max(0F, speed) * METEOR_POWER_PER_SPEED
                + (size - 1F) * METEOR_POWER_PER_SIZE);
        net.minecraft.world.level.ExplosionDamageCalculator spare = new net.minecraft.world.level.ExplosionDamageCalculator() {
            @Override
            public boolean shouldDamageEntity(net.minecraft.world.level.Explosion explosion, Entity entity) {
                return entity != Astrevore.this && entity != rider;
            }
        };
        level().explode(this, null, spare, at.x, at.y, at.z, power, true, Level.ExplosionInteraction.TNT);
        ServerLevel server = (ServerLevel) level();
        // grosse météorite : un vrai cratère, creusé sur plusieurs ticks
        int crater = (int) Math.min(CRATER_MAX, CRATER_BASE + (size - 1F) * CRATER_PER_SIZE);
        if (size > 1.5F) {
            MeteorCrater.dig(server, at, crater);
            server.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS,
                    Math.min(40F, 4F + size), 0.4F);
            server.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS,
                    Math.min(40F, 4F + size), 0.5F);
        }
        server.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 2, 1, 1, 1, 0);
        double spread = 2 + Math.max(power * 0.3, crater * 0.5); // gerbe à la taille de l'explosion
        server.sendParticles(com.ultracraft.weapon.ModParticles.METEOR_PLASMA.get(), at.x, at.y, at.z, (int) Math.min(1500, 120 + crater * 20), spread, spread, spread, 0.6 + power * 0.02);
        server.sendParticles(com.ultracraft.weapon.ModParticles.METEOR_EMBER.get(), at.x, at.y, at.z, (int) Math.min(800, 80 + crater * 10), spread * 0.5, spread * 0.5, spread * 0.5, 0.8 + power * 0.03);
        for (int i = 0; i < 3 + crater / 4; i++) {
            server.sendParticles(com.ultracraft.weapon.ModParticles.METEOR_RING.get(), at.x, at.y + i, at.z, 1, 0, 0, 0, 0);
        }
        if (crater > 6) {
            server.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, Math.min(40, crater / 2), crater * 0.4, crater * 0.3, crater * 0.4, 0);
        }
    }

    /**
     * Vol piloté avec une vraie physique : le dragon tourne vers où regarde le cavalier (vite quand il est
     * lent, large quand il est rapide), avance par la poussée de ses ailes et réacteurs, garde son élan,
     * accélère en piqué et ralentit en montée (gravité), et ses ailes le portent d'autant plus qu'il va
     * vite. Sans élan, il plane en descendant. Saut = battement d'ailes, sprint = réacteurs, S = freins.
     */
    private void rideTravel(Player rider) {
        Vec3 v = getDeltaMovement();
        float forward = rider.zza;
        double speed = v.length();
        float turn = (float) Mth.lerp(Math.min(1.0, speed / 2.0), TURN_SLOW, TURN_FAST);
        float yawBefore = getYRot(), pitchBefore = getXRot();
        setYRot(Mth.approachDegrees(getYRot(), rider.getYRot(), onGround() ? 10F : turn));
        yBodyRot = getYRot();
        yHeadRot = getYRot();
        if (onGround() && !riderUp) {
            // posé : il avance lentement (pas encore d'animation de marche)
            setXRot(0);
            Vec3 want = Vec3.directionFromRotation(0, getYRot()).scale(forward * 0.25);
            setDeltaMovement(want.x, v.y - 0.08, want.z);
            move(MoverType.SELF, getDeltaMovement());
            calculateEntityAnimation(false);
            return;
        }
        // le nez suit le regard du cavalier (un peu en retard)
        float noseWanted = Mth.clamp(rider.getXRot(), -70F, 75F);
        setXRot(Mth.approachDegrees(getXRot(), noseWanted, Math.max(2F, turn * 0.7F)));
        Vec3 heading = Vec3.directionFromRotation(getXRot(), getYRot());
        // ligne droite : l'élan monte tant qu'il avance sans tourner, et retombe vite sinon
        // seuls les virages gauche/droite comptent : monter ou descendre ne casse pas la ligne droite
        float turning = Math.abs(Mth.wrapDegrees(getYRot() - yawBefore));
        if (forward > 0 && turning >= STRAIGHT_TURN && turning < STRAIGHT_SOFT_TURN && straightTicks > 0) {
            // virage souple : l'élan est gardé tel quel
        } else if (forward > 0 && turning < STRAIGHT_TURN) {
            straightTicks++;
            if (straightTicks == METEOR_TICKS) {
                level().playLocalSound(getX(), getY(), getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 4F, 0.5F, false);
            }
            if (straightTicks == STRAIGHT_KICK) {
                v = v.add(heading.scale(STRAIGHT_KICK_SPEED)); // le grand coup d'accélération
                level().playLocalSound(getX(), getY(), getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH,
                        SoundSource.PLAYERS, 3F, 0.6F, false);
                for (boolean left : new boolean[] { true, false }) {
                    for (Vec3 p : nozzles(left))
                    for (int i = 0; i < 6; i++) {
                        level().addParticle(com.ultracraft.weapon.ModParticles.JET_FLAME.get(), p.x, p.y, p.z, -heading.x * 0.5 + (random.nextDouble() - 0.5) * 0.2,
                                -heading.y * 0.5, -heading.z * 0.5 + (random.nextDouble() - 0.5) * 0.2);
                    }
                }
            }
        } else {
            straightTicks = Math.max(0, straightTicks - (forward > 0 ? 8 : 15));
        }
        double straight = straightTicks < STRAIGHT_KICK ? 0
                : Math.min(1.0, (straightTicks - STRAIGHT_KICK) / (double) (STRAIGHT_FULL - STRAIGHT_KICK));
        // poussée (multipliée par l'élan de la ligne droite)
        if (forward > 0) {
            double thrust = (riderBoost ? BOOST_THRUST : THRUST) * (1 + (straightTicks >= STRAIGHT_KICK ? 1 : 0)
                    + straight * STRAIGHT_THRUST_BONUS);
            v = v.add(heading.scale(thrust * forward));
        }
        if (riderUp) {
            v = v.add(0, FLAP, 0); // battement d'ailes : utile pour décoller ou monter sans élan
        }
        // les ailes réorientent l'élan dans l'axe du corps (comme un avion) : en piqué il garde sa vitesse
        speed = v.length();
        if (speed > 0.05) {
            double grip = 0.12 * Math.min(1.0, speed / LIFT_SPEED);
            v = v.add(heading.scale(speed).subtract(v).scale(grip));
        }
        // gravité, et portance des ailes selon la vitesse horizontale
        double horizontal = Math.sqrt(v.x * v.x + v.z * v.z);
        double lift = FLY_GRAVITY * Math.min(1.1, horizontal / LIFT_SPEED);
        if (forward > 0) {
            lift = FLY_GRAVITY; // en vol propulsé, monter ou descendre ne fait ni perdre ni gagner de vitesse
        }
        v = v.add(0, lift - FLY_GRAVITY, 0);
        // frottement de l'air (freins avec S), vitesse max, chute plafonnée quand il plane
        v = v.scale(forward < 0 ? BRAKE_DRAG : AIR_DRAG);
        double maxSpeed = Mth.lerp(straight, MAX_FLY_SPEED, STRAIGHT_MAX_SPEED);
        if (v.length() > maxSpeed) {
            v = v.normalize().scale(Math.max(maxSpeed, v.length() * 0.97)); // au-dessus : ralentit en douceur
        }
        if (!riderBoost && v.y < -GLIDE_FALL && getXRot() < 30F) {
            v = new Vec3(v.x, Mth.lerp(0.2, v.y, -GLIDE_FALL), v.z);
        }
        setDeltaMovement(v);
        boolean meteor = isMeteor();
        move(MoverType.SELF, v);
        if (meteor && (horizontalCollision || verticalCollision)) {
            // la météorite s'écrase : explosion (serveur), le dragon rebondit et perd son élan
            Vec3 nose = position().add(modelPoint(0, NOSE_Y, NOSE_Z, 1F));
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                    new com.ultracraft.network.MeteorImpactPayload(nose.x, nose.y, nose.z, (float) v.length(), meteorSize()));
            straightTicks = 0;
            setDeltaMovement(v.normalize().scale(-0.6).add(0, 0.5, 0));
        } else if (horizontalCollision) {
            setDeltaMovement(getDeltaMovement().multiply(0.3, 1, 0.3));
        }
        calculateEntityAnimation(true);
    }

    /** Tir demandé par le cavalier : un orbe part d'une aile vers où il regarde. */
    public void riderShoot(Player rider) {
        if (riderShotCooldown > 0 || level().isClientSide) {
            return;
        }
        riderShotCooldown = RIDER_SHOT_COOLDOWN;
        shotsLeft++;
        Vec3 from = wingTip(shotsLeft % 2 == 0);
        AstrevoreBolt bolt = new AstrevoreBolt(ModEntities.ASTREVORE_BOLT.get(), level());
        bolt.setOwner(rider);
        bolt.setPos(from);
        Vec3 aim = rider.getLookAngle();
        bolt.shoot(aim.x, aim.y, aim.z, 2.0F, 0.5F);
        level().addFreshEntity(bolt);
        playSound(SoundEvents.BLAZE_SHOOT, 2F, 1.4F);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (ownerId != null) {
            tag.putUUID("Owner", ownerId);
        }
    }

    @Override
    public void travel(Vec3 input) {
        if (getControllingPassenger() instanceof Player rider) {
            if (level().isClientSide) {
                rideTravel(rider); // seul le client du cavalier fait voler le dragon
            }
            return;
        }
        if (isFlying()) {
            move(MoverType.SELF, getDeltaMovement());
            if (getState() == STATE_HOVER || getState() == STATE_IDLE) {
                setDeltaMovement(getDeltaMovement().scale(0.94));
            }
            calculateEntityAnimation(true);
        } else {
            super.travel(input);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() == this || source.getDirectEntity() instanceof AstrevoreBolt bolt
                && (bolt.getOwner() == this || bolt.getOwner() != null && bolt.getOwner().getVehicle() == this)) {
            return false; // ses propres explosions et orbes (même tirés par son cavalier) ne le blessent pas
        }
        if (source.getEntity() != null && hasPassenger(source.getEntity())) {
            return false; // son cavalier ne le blesse pas
        }
        return super.hurt(source, amount);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return false;
    }

    // ------------------------------------------------------------------ barre de boss
    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossEvent.removePlayer(player);
    }

    @Override
    public void setCustomName(net.minecraft.network.chat.Component name) {
        super.setCustomName(name);
        bossEvent.setName(getDisplayName());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Owner")) {
            ownerId = tag.getUUID("Owner");
        }
        if (hasCustomName()) {
            bossEvent.setName(getDisplayName());
        }
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(4 * MODEL_SCALE);
    }

    // ------------------------------------------------------------------ animations (GeckoLib)
    public static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.astrevore.idle");
    public static final RawAnimation FLY = RawAnimation.begin().thenLoop("animation.astrevore.fly");

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 8, state -> {
            state.getController().setAnimationSpeed(getState() == STATE_DASH || getState() == STATE_ASCEND ? 2.0 : 1.0);
            return state.setAndContinue(isFlying() ? FLY : IDLE);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return geoCache;
    }

    @EventBusSubscriber(modid = Ultracraft.MODID)
    static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        static void onAttributes(EntityAttributeCreationEvent event) {
            event.put(ModEntities.ASTREVORE.get(), createAttributes().build());
        }
    }
}
