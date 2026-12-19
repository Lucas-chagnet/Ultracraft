package com.ultracraft.boss;

import com.ultracraft.Ultracraft;
import com.ultracraft.weapon.ModEntities;

import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
    /** Au sol : marche vers sa cible. */
    public static final int STATE_STALK = 1;
    /** S'envole et vise, réacteurs qui chauffent. */
    public static final int STATE_TAKEOFF = 2;
    /** Charge en ligne droite, très vite. */
    public static final int STATE_CHARGE = 3;
    /** Coup de griffe d'une patte avant. */
    public static final int STATE_CLAW = 4;
    /** Se cabre et écrase le sol des deux pattes avant : onde de choc. */
    public static final int STATE_STOMP = 5;
    /** Freine et redescend se poser. */
    public static final int STATE_LANDING = 6;
    /** Immobile au sol (après une charge, un choc ou un parry) : le moment de le frapper. */
    public static final int STATE_RECOVER = 8;
    /** À bout de forces (1/9 de sa vie, pas encore apprivoisé) : à terre, il ne se bat plus. Le soigner l'apprivoise. */
    public static final int STATE_SUBDUED = 9;
    /** Apprivoisé : son maître l'a quitté en vol, il vole à côté de lui (puis se pose près de lui). */
    public static final int STATE_FOLLOW = 10;

    private static final EntityDataAccessor<Integer> STATE =
            SynchedEntityData.defineId(Astrevore.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> FLYING =
            SynchedEntityData.defineId(Astrevore.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> ENRAGED =
            SynchedEntityData.defineId(Astrevore.class, EntityDataSerializers.BOOLEAN);
    /** Change à chaque nouvelle action (même répétée) : le client recompte le temps de l'action. */
    private static final EntityDataAccessor<Integer> SERIAL =
            SynchedEntityData.defineId(Astrevore.class, EntityDataSerializers.INT);
    /** Patte qui griffe : gauche ou droite. */
    private static final EntityDataAccessor<Boolean> CLAW_LEFT =
            SynchedEntityData.defineId(Astrevore.class, EntityDataSerializers.BOOLEAN);
    /** Esquives du cavalier : leur nombre x 2 (+1 si vers la droite). Chaque client y lance le tonneau. */
    private static final EntityDataAccessor<Integer> DODGE =
            SynchedEntityData.defineId(Astrevore.class, EntityDataSerializers.INT);
    /** Son maître (celui qui l'a apprivoisé) : vide tant qu'il est sauvage. */
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(Astrevore.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Boolean> SADDLED =
            SynchedEntityData.defineId(Astrevore.class, EntityDataSerializers.BOOLEAN);

    // ------------------------------------------------------------------ réglages
    /** Taille du modèle en jeu (le modèle Blockbench fait ~4,5 blocs de long : ~12 blocs en jeu). */
    public static final float MODEL_SCALE = 2.8F;
    /** Hauteur (unités Blockbench) du point autour duquel tout le corps s'incline en vol. */
    public static final float PITCH_PIVOT = 12F;
    /** Selle : hauteur et avancée sur le dos (unités Blockbench). */
    private static final double SEAT_Y = 13.0;
    private static final double SEAT_Z = 0.0;
    // ---- combat au sol
    /** Vitesse de marche (blocs/tick) et rotation au sol (degrés/tick : il est énorme, il tourne lentement). */
    private static final double WALK_SPEED = 0.32;
    private static final float TURN_ON_GROUND = 5F;
    /** Il s'arrête de marcher à cette distance (centre à centre) pour frapper. */
    private static final double MELEE_STOP = 5.5;
    private static final double CLAW_RANGE = 8.5;
    private static final double CLAW_REACH = 8.0;
    public static final int CLAW_TICKS = 22;
    /** Tick où la griffe frappe (avant : patte levée, c'est le signal pour esquiver). */
    public static final int CLAW_HIT = 12;
    private static final float CLAW_DAMAGE = 16F;
    public static final int STOMP_TICKS = 34;
    /** Tick où les pattes retombent (on peut sauter par-dessus l'onde de choc). */
    public static final int STOMP_HIT = 22;
    private static final double STOMP_RADIUS = 9;
    private static final double STOMP_PREFERRED = 5;
    private static final float STOMP_DAMAGE = 18F;
    private static final int MELEE_COOLDOWN = 20;
    // ---- envol et charge
    /** Cible plus loin que ça : il s'envole pour la charger. */
    private static final double CHARGE_MIN_DISTANCE = 16;
    /** Il n'arrive pas à l'atteindre à pied depuis ce temps : il charge. */
    private static final int STALK_GIVE_UP = 120;
    private static final int TAKEOFF_TICKS = 22;
    /** Enragé, il enchaîne une 2e charge sans se poser : demi-tour plus court. */
    private static final int TAKEOFF_CHAIN = 14;
    private static final double TAKEOFF_HEIGHT = 4;
    private static final double CHARGE_SPEED = 3.6;
    private static final int CHARGE_MAX_TICKS = 30;
    /** Il continue sa ligne jusqu'à dépasser sa cible de ça (blocs). */
    private static final double CHARGE_OVERSHOOT = 12;
    private static final float CHARGE_DAMAGE = 22F;
    private static final int CHARGE_COOLDOWN = 160;
    /** Charge qui finit dans un mur ou le sol : explosion, puis sonné. */
    private static final float CRASH_EXPLOSION = 3.5F;
    private static final int CRASH_STUN = 70;
    private static final int LANDING_MAX = 60;
    private static final int RECOVER_TICKS = 16;
    // ---- dressage et monture
    /** Part de sa vie où il s'effondre, à bout de forces : le coup qui la franchit l'y arrête net. */
    private static final float SUBDUE_HEALTH = 1F / 9F;
    /** Soins (points de vie) : viande, et pomme d'or une fois apprivoisé. */
    private static final float MEAT_HEAL = 25F;
    private static final float GOLDEN_HEAL = 120F;
    // ---- il suit son maître en vol
    /** Écart sur le côté du maître (blocs) : ses ailes font ~11 blocs d'envergure. */
    private static final double FOLLOW_SIDE = 10;
    /** Il se place là où le maître sera dans ce nombre de ticks (pour rester à sa hauteur). */
    private static final double FOLLOW_LEAD = 3;
    /** Plus loin que ça, il abandonne (le maître a été téléporté, par exemple). */
    private static final double FOLLOW_RANGE = 160;
    private static final double FOLLOW_MAX_SPEED = 6.5;

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossEvent = (ServerBossEvent) new ServerBossEvent(
            getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10).setDarkenScreen(true);

    private int stateTicks;
    private int stateDuration;
    private int shotsLeft;
    private int meleeCooldown = 20;
    private int chargeCooldown = 60;
    private int chargesLeft;
    private int clawCombo;
    private int pendingRecover = RECOVER_TICKS;
    private Vec3 chargeDir = Vec3.ZERO;
    private Vec3 chargeCenter = Vec3.ZERO;
    private final java.util.Set<Integer> chargeHit = new java.util.HashSet<>();
    /** Côté client : temps (ticks) depuis le début de l'action en cours, pour les poses d'attaque. */
    private int clientStateTicks;
    private int lastSerial = -1;
    /** Côté client : vol stationnaire (en l'air sans avancer, ou en montant sur place). */
    public boolean hovering;
    /** Côté client : bout des ailes-réacteurs tel qu'il est dessiné (rempli par le rendu), [0] gauche, [1] droite. */
    public final Vec3[] hoverTips = new Vec3[2];
    public int hoverTipsTick = -100;

    // ---- chevauchée
    /** Touches du cavalier (remplies côté client par AstrevoreClient) : monter, réacteurs à fond. */
    public boolean riderUp;
    public boolean riderBoost;
    /** Croisière (double appui sur avancer) : il avance tout seul, comme si la touche restait enfoncée. */
    public boolean riderCruise;
    /** Esquive demandée (double appui sur gauche ou droite) : -1 gauche, +1 droite, 0 rien. */
    public int riderDodge;
    private int riderShotCooldown;
    /** Il suit son maître qui l'a quitté en vol, et de quel côté de lui il vole (+1 droite, -1 gauche). */
    private boolean following;
    private int followSide = 1;
    /** Vitesse quand il est chevauché, vue par le serveur (le vol est calculé chez le cavalier). */
    private Vec3 riddenVelocity = Vec3.ZERO;
    private Vec3 lastRiddenPos;
    /** Le coup en cours ne peut pas être arrêté à 1/9 de sa vie (/kill, vide…). */
    private boolean inHurt;
    private boolean hurtBypasses;
    /** Côté client : 0 debout, 1 effondré à bout de forces (lissé, pour la pose). */
    public float subdued;
    public float subduedO;
    /** Ticks passés en ligne droite (vol piloté, côté client du cavalier). */
    private int straightTicks;
    // physique du vol piloté : DragonFlight (partagée avec les ailes d'Astrévore du joueur) ; ici, ce qui
    // n'est qu'au dragon (élan de la ligne droite, météorite, esquive)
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
    /** Inclinaison (degrés) quand il glisse sur le côté à pleine vitesse de glissade. */
    private static final float SLIDE_BANK = 20F;
    /** Esquive (double appui gauche / droite) : ~6 blocs de côté en DODGE_TICKS ticks, avec un tonneau. */
    private static final int DODGE_TICKS = 7;
    private static final double DODGE_SPEED = 1.5;
    private static final int DODGE_COOLDOWN = 18;
    private static final int BARREL_TICKS = 11;
    private double slide;
    private int dodgeTicks;
    private int dodgeDir;
    private int dodgeCooldown;
    // ---- côté client : tonneau (tour complet sur lui-même pendant une esquive), pour tous les joueurs
    private float barrel;
    private float barrelO;
    private int barrelTicks;
    private int barrelDir;
    private boolean barrelPending;
    private int lastDodgeSync = Integer.MIN_VALUE;
    /** Le client du cavalier a déjà lancé son tonneau : il ignore l'écho du serveur. */
    private boolean skipDodgeSync;

    // ---- côté client : roulis (inclinaison sur le côté dans les virages), calculé chez chaque joueur
    public float roll;
    public float rollO;

    // ---- côté client : pattes posées sur le terrain (lissées entre les images)
    /** Côté client, pour le rendu des pattes : corps penché/monté selon le terrain, pieds, marche. */
    public float fitPitch, fitRoll, fitOffset, zMid, groundBlend, soleAvgY;
    public final float[][] soleNeutral = { { 0.31F, 0.1F }, { -0.31F, 0.1F }, { 0.28F, -1.08F }, { -0.28F, -1.08F } };
    public float walkDist, walkDistO, walkAmount, walkAmountO;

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
        builder.define(SERIAL, 0);
        builder.define(CLAW_LEFT, false);
        builder.define(DODGE, 0);
        builder.define(OWNER, Optional.empty());
        builder.define(SADDLED, false);
    }

    /** Apprivoisé : il a un maître, ne se bat plus et n'est plus un boss. */
    public boolean isTamed() {
        return entityData.get(OWNER).isPresent();
    }

    public boolean isOwnedBy(Player player) {
        return entityData.get(OWNER).map(player.getUUID()::equals).orElse(false);
    }

    public boolean isSaddled() {
        return entityData.get(SADDLED);
    }

    private Player getOwner() {
        return entityData.get(OWNER).map(level()::getPlayerByUUID).orElse(null);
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

    public boolean isClawLeft() {
        return entityData.get(CLAW_LEFT);
    }

    /** Côté client : temps écoulé dans l'action en cours (ticks, avec la fraction d'image). */
    public float stateTime(float partialTick) {
        return clientStateTicks + partialTick;
    }

    private void setState(int state, int duration) {
        entityData.set(STATE, state);
        entityData.set(SERIAL, entityData.get(SERIAL) + 1);
        stateTicks = 0;
        stateDuration = duration;
    }

    // ------------------------------------------------------------------ IA (serveur)
    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        bossEvent.setProgress(getHealth() / getMaxHealth());
        bossEvent.setVisible(!isVehicle() && !isTamed());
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
            // sa vitesse, que le serveur ne voit qu'à travers ses positions : il la garde quand on le quitte
            if (lastRiddenPos != null) {
                riddenVelocity = riddenVelocity.lerp(position().subtract(lastRiddenPos), 0.5);
            }
            lastRiddenPos = position();
            return;
        }
        lastRiddenPos = null;
        if (getState() == STATE_SUBDUED) {
            subduedStep();
            return;
        }
        if (isTamed()) {
            setTarget(null); // apprivoisé : il ne se bat plus
            if (following) {
                followStep();
                return;
            }
            if (getState() != STATE_IDLE) {
                setState(STATE_IDLE, 0);
            }
            idleStep();
            return;
        }
        if (!isEnraged() && getHealth() < getMaxHealth() * 0.5F) {
            entityData.set(ENRAGED, true);
            playSound(SoundEvents.ENDER_DRAGON_GROWL, 6F, 0.8F);
            ((ServerLevel) level()).sendParticles(ParticleTypes.FLAME, getX(), getY() + 1.5, getZ(), 120, 2, 1.5, 2, 0.2);
        }
        if (meleeCooldown > 0) {
            meleeCooldown--;
        }
        if (chargeCooldown > 0) {
            chargeCooldown--;
        }
        stateTicks++;
        LivingEntity target = getTarget();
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
            case STATE_IDLE -> setState(isFlying() ? STATE_LANDING : STATE_STALK, LANDING_MAX);
            case STATE_STALK -> stalkStep(target);
            case STATE_CLAW -> clawStep(target);
            case STATE_STOMP -> stompStep();
            case STATE_TAKEOFF -> takeOffStep(target);
            case STATE_CHARGE -> chargeStep(target);
            case STATE_LANDING -> landingStep();
            case STATE_RECOVER -> recoverStep();
            default -> setState(STATE_STALK, 0);
        }
    }

    private double rage(double normal, double enraged) {
        return isEnraged() ? enraged : normal;
    }

    // ------------------------------------------------------------------ dressage
    /** À 1/9 de sa vie : il s'effondre, à bout de forces. Le soigner avec une pomme d'or l'apprivoise. */
    private void subdue() {
        ejectPassengers(); // un sauvage monté en créatif : il désarçonne son cavalier
        setState(STATE_SUBDUED, 0);
        setTarget(null);
        setNoGravity(false); // il tombe s'il volait
        bossEvent.setColor(BossEvent.BossBarColor.WHITE);
        playSound(SoundEvents.ENDER_DRAGON_HURT, 6F, 0.5F);
        playSound(SoundEvents.ENDER_DRAGON_GROWL, 4F, 0.4F);
        if (level() instanceof ServerLevel server) {
            Vec3 c = getBoundingBox().getCenter();
            server.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 60, 2.5, 1.5, 2.5, 0.05);
            for (ServerPlayer p : server.getPlayers(p -> p.distanceToSqr(this) < 64 * 64)) {
                p.displayClientMessage(Component.translatable("message.ultracraft.astrevore_subdued"), true);
            }
        }
    }

    /** À terre : il ne bouge plus (il tombe s'il volait) et fume, en attendant d'être soigné... ou achevé. */
    private void subduedStep() {
        setTarget(null);
        Vec3 v = getDeltaMovement();
        if (isFlying()) {
            setDeltaMovement(v.x * 0.9, Math.max(v.y - 0.08, -2.0), v.z * 0.9);
            if (onGround()) {
                land();
            }
        } else {
            setDeltaMovement(v.x * 0.5, v.y, v.z * 0.5);
        }
        setXRot(Mth.approachDegrees(getXRot(), 0F, 4F));
        if (tickCount % 10 == 0 && level() instanceof ServerLevel server) {
            Vec3 c = getBoundingBox().getCenter();
            server.sendParticles(ParticleTypes.SMOKE, c.x, c.y + 1, c.z, 6, 2, 0.8, 2, 0.01);
        }
    }

    /** Soigné à bout de forces : ce joueur devient son maître. */
    private void tame(Player player) {
        entityData.set(OWNER, Optional.of(player.getUUID()));
        entityData.set(ENRAGED, false);
        setHealth(getMaxHealth());
        setTarget(null);
        setLastHurtByMob(null);
        setState(STATE_IDLE, 0);
        bossEvent.setVisible(false);
        playSound(SoundEvents.PLAYER_LEVELUP, 3F, 0.6F);
        playSound(SoundEvents.ENDER_DRAGON_GROWL, 3F, 1.4F);
        if (level() instanceof ServerLevel server) {
            Vec3 c = getBoundingBox().getCenter();
            server.sendParticles(ParticleTypes.HEART, c.x, c.y + 1.5, c.z, 25, 2.5, 1.2, 2.5, 0.1);
            server.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.x, c.y, c.z, 40, 3, 1.5, 3, 0.1);
        }
        player.displayClientMessage(Component.translatable("message.ultracraft.astrevore_tamed"), false);
    }

    // ------------------------------------------------------------------ il suit son maître en vol
    /**
     * Son maître l'a quitté en vol : il vole à côté de lui (à la même hauteur, à ~10 blocs sur le côté, à
     * sa vitesse) tant qu'il est en l'air, puis se pose près de lui quand il atterrit.
     */
    private void followStep() {
        Player owner = getOwner();
        if (owner == null || !owner.isAlive() || owner.isSpectator() || owner.getVehicle() != null
                || owner.distanceToSqr(this) > FOLLOW_RANGE * FOLLOW_RANGE) {
            following = false;
            setState(STATE_IDLE, 0);
            return;
        }
        if (getState() != STATE_FOLLOW) {
            setState(STATE_FOLLOW, 0);
        }
        Vec3 ov = owner.getKnownMovement();
        Vec3 flat = new Vec3(ov.x, 0, ov.z);
        Vec3 heading = flat.lengthSqr() > 0.0025 ? flat.normalize() : Vec3.directionFromRotation(0, owner.getYRot());
        Vec3 right = new Vec3(-heading.z, 0, heading.x);
        Vec3 v = getDeltaMovement();
        if (owner.isFallFlying() || !owner.onGround()) {
            if (!isFlying()) {
                takeOff();
            }
            // il reste du côté où il est (il ne traverse pas le joueur pour changer de côté)
            double side = position().subtract(owner.position()).dot(right);
            if (Math.abs(side) > 3) {
                followSide = side > 0 ? 1 : -1;
            }
            Vec3 spot = owner.position().add(right.scale(followSide * FOLLOW_SIDE)).add(ov.scale(FOLLOW_LEAD))
                    .add(0, -1.5, 0); // ses ailes à la hauteur du joueur
            Vec3 to = spot.subtract(position());
            Vec3 wanted = ov.add(to.scale(0.12));
            double max = Math.min(FOLLOW_MAX_SPEED, ov.length() + 1.5 + to.length() * 0.05);
            if (wanted.length() > max) {
                wanted = wanted.normalize().scale(max);
            }
            v = v.add(wanted.subtract(v).scale(0.25));
            setDeltaMovement(v);
            if (v.length() > 0.15) {
                faceTowards(v, 10F);
            } else {
                faceTowards(heading, 6F);
                setXRot(Mth.approachDegrees(getXRot(), 0F, 6F));
            }
            return;
        }
        // le maître a atterri : il se pose à côté de lui
        Vec3 spot = groundUnder(owner.position().add(right.scale(followSide * (FOLLOW_SIDE - 1))));
        Vec3 to = spot.subtract(position());
        Vec3 toFlat = new Vec3(to.x, 0, to.z);
        if (onGround() || !isFlying()) {
            land();
            following = false;
            setState(STATE_IDLE, 0);
            faceTowards(new Vec3(owner.getX() - getX(), 0, owner.getZ() - getZ()), 30F);
            setXRot(0);
            return;
        }
        double dist = toFlat.length();
        Vec3 wanted = dist > 1.2 ? toFlat.normalize().scale(Math.min(1.4, dist * 0.15)) : Vec3.ZERO;
        double vy = dist > 8 ? Mth.clamp((spot.y + 4 - getY()) * 0.1, -0.6, 0.6) : -0.45; // au-dessus, puis il descend
        v = v.add(new Vec3(wanted.x, vy, wanted.z).subtract(v).scale(0.2));
        setDeltaMovement(v);
        faceTowards(toFlat.lengthSqr() > 1 ? toFlat : new Vec3(owner.getX() - getX(), 0, owner.getZ() - getZ()), 8F);
        setXRot(Mth.approachDegrees(getXRot(), 0F, 4F));
    }

    /** Son maître descend de son dos en l'air : il garde son élan et le suit en volant à côté de lui. */
    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide && passenger instanceof Player player && isOwnedBy(player) && !onGround()) {
            following = true;
            entityData.set(FLYING, true);
            setNoGravity(true);
            setDeltaMovement(riddenVelocity);
            followSide = 1;
            setState(STATE_FOLLOW, 0);
        }
        riddenVelocity = Vec3.ZERO;
    }

    private void takeOff() {
        entityData.set(FLYING, true);
        setNoGravity(true);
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

    /** Devant lui (à plat). */
    private Vec3 forward() {
        float yaw = getYRot() * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
    }

    /** Sa gauche (à plat). */
    private Vec3 leftSide() {
        float yaw = getYRot() * Mth.DEG_TO_RAD;
        return new Vec3(Mth.cos(yaw), 0, Mth.sin(yaw));
    }

    private void stopWalking() {
        Vec3 v = getDeltaMovement();
        setDeltaMovement(v.x * 0.5, v.y, v.z * 0.5);
    }

    private boolean canHit(LivingEntity e) {
        return e != this && e.isAlive() && !hasPassenger(e) && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    /** Au sol : marche vers sa cible puis frappe de la patte ou piétine ; de loin, s'envole pour la charger. */
    private void stalkStep(LivingEntity target) {
        if (isFlying()) {
            setState(STATE_LANDING, LANDING_MAX);
            return;
        }
        Vec3 to = target.position().subtract(position());
        Vec3 flat = new Vec3(to.x, 0, to.z);
        double dist = flat.length();
        faceTowards(flat, (float) rage(TURN_ON_GROUND, TURN_ON_GROUND * 1.4));
        setXRot(0);
        Vec3 fwd = forward();
        boolean facing = dist < 0.1 || fwd.dot(flat.normalize()) > 0.75;
        if (dist > MELEE_STOP) {
            double speed = rage(WALK_SPEED, WALK_SPEED * 1.3) * (facing ? 1 : 0.35);
            Vec3 v = getDeltaMovement();
            setDeltaMovement(fwd.x * speed, v.y, fwd.z * speed);
            if (tickCount % 12 == 0 && onGround()) {
                playSound(SoundEvents.RAVAGER_STEP, 3F, 0.5F);
            }
        } else {
            stopWalking();
        }
        if (dist < CLAW_RANGE && facing && meleeCooldown <= 0 && Math.abs(to.y) < 4) {
            chooseMelee(target, flat);
            return;
        }
        boolean far = dist > CHARGE_MIN_DISTANCE;
        boolean stuck = stateTicks > STALK_GIVE_UP; // il n'arrive pas à l'atteindre à pied
        boolean above = to.y > 5;
        if (chargeCooldown <= 0 && (far || stuck || above || dist > 10 && random.nextFloat() < 0.01F)) {
            chargesLeft = isEnraged() ? 2 : 1;
            startTakeOff(TAKEOFF_TICKS);
        }
    }

    private void chooseMelee(LivingEntity target, Vec3 flat) {
        int around = level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(STOMP_RADIUS * 0.6), this::canHit).size();
        boolean close = flat.length() < STOMP_PREFERRED || around > 1;
        if (random.nextFloat() < (close ? 0.6F : 0.25F)) {
            playSound(SoundEvents.ENDER_DRAGON_GROWL, 4F, 1.1F);
            setState(STATE_STOMP, STOMP_TICKS);
        } else {
            entityData.set(CLAW_LEFT, flat.dot(leftSide()) > 0); // la patte du côté de sa cible
            clawCombo = isEnraged() ? 1 : 0;
            setState(STATE_CLAW, CLAW_TICKS);
        }
    }

    /** Coup de griffe : patte levée (le signal), puis elle balaie devant lui. */
    private void clawStep(LivingEntity target) {
        stopWalking();
        if (stateTicks < CLAW_HIT) {
            Vec3 to = target.position().subtract(position());
            faceTowards(new Vec3(to.x, 0, to.z), 6F);
            setXRot(0);
        }
        if (stateTicks == 2) {
            playSound(SoundEvents.RAVAGER_ROAR, 3F, 1.3F);
        }
        if (stateTicks == CLAW_HIT) {
            clawHit();
        }
        if (stateTicks >= stateDuration) {
            if (clawCombo > 0) {
                clawCombo--; // enragé : l'autre patte enchaîne
                entityData.set(CLAW_LEFT, !isClawLeft());
                setState(STATE_CLAW, CLAW_TICKS);
            } else {
                meleeCooldown = (int) rage(MELEE_COOLDOWN, MELEE_COOLDOWN * 0.5);
                setState(STATE_STALK, 0);
            }
        }
    }

    private void clawHit() {
        Vec3 fwd = forward();
        Vec3 side = leftSide().scale(isClawLeft() ? 1 : -1);
        Vec3 center = position().add(fwd.scale(CLAW_REACH * 0.55));
        AABB zone = new AABB(center, center).inflate(CLAW_REACH * 0.6, 3, CLAW_REACH * 0.6).move(0, 1.5, 0);
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, zone, this::canHit)) {
            Vec3 to = e.position().subtract(position());
            Vec3 flat = new Vec3(to.x, 0, to.z);
            if (flat.length() > CLAW_REACH || flat.length() > 1 && fwd.dot(flat.normalize()) < 0.1) {
                continue; // trop loin, ou pas devant lui
            }
            e.hurt(damageSources().mobAttack(this), (float) rage(CLAW_DAMAGE, CLAW_DAMAGE * 1.3));
            Vec3 push = side.scale(-1).add(fwd).normalize().scale(1.8); // balayé vers l'autre côté
            e.setDeltaMovement(push.x, 0.5, push.z);
            e.hurtMarked = true;
        }
        ServerLevel server = (ServerLevel) level();
        // griffure brûlante (trois coups presque parallèles) dressée devant lui, et étincelles arrachées le long de l'arc
        Vec3 slash = position().add(fwd.scale(4)).add(side.scale(0.8));
        server.sendParticles(com.ultracraft.weapon.ModParticles.CLAW_SLASH.get(), slash.x, getY() + 3.0, slash.z, 0,
                fwd.x, isClawLeft() ? 1 : -1, fwd.z, 1.0);
        for (int i = 0; i <= 10; i++) {
            double a = Math.PI * i / 10; // arc de la patte qui balaie, d'un côté à l'autre
            Vec3 p = position().add(side.scale(Math.cos(a) * 4)).add(fwd.scale(1.5 + Math.sin(a) * 3.5));
            Vec3 v = side.scale(-0.35).add(fwd.scale(0.2)).add(0, 0.25, 0);
            server.sendParticles(com.ultracraft.weapon.ModParticles.METEOR_EMBER.get(), p.x, getY() + 1.4, p.z, 0, v.x, v.y, v.z, 1.0);
        }
        playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 4F, 0.5F);
        playSound(SoundEvents.RAVAGER_ATTACK, 4F, 0.7F);
    }

    /** Se cabre, puis écrase le sol : onde de choc autour de ses pattes avant (on l'évite en sautant). */
    private void stompStep() {
        stopWalking();
        if (stateTicks == 4) {
            playSound(SoundEvents.RAVAGER_ROAR, 5F, 0.6F);
        }
        if (stateTicks == STOMP_HIT) {
            stompHit();
        }
        if (stateTicks > STOMP_HIT && stateTicks <= STOMP_HIT + 8) {
            stompRing((stateTicks - STOMP_HIT) / 8.0);
        }
        if (stateTicks >= stateDuration) {
            meleeCooldown = (int) rage(MELEE_COOLDOWN, MELEE_COOLDOWN * 0.5);
            setState(STATE_STALK, 0);
        }
    }

    private Vec3 stompCenter() {
        return position().add(forward().scale(2.0));
    }

    private void stompHit() {
        Vec3 c = stompCenter();
        double radius = rage(STOMP_RADIUS, STOMP_RADIUS * 1.3);
        AABB zone = new AABB(c, c).inflate(radius, 3, radius);
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, zone, this::canHit)) {
            Vec3 away = e.position().subtract(c);
            double d = new Vec3(away.x, 0, away.z).length();
            if (d > radius || !e.onGround() && e.getY() > getY() + 1.0) {
                continue; // trop loin, ou en l'air : il a sauté par-dessus
            }
            float k = (float) (1 - d / radius * 0.5);
            e.hurt(damageSources().mobAttack(this), (float) rage(STOMP_DAMAGE, STOMP_DAMAGE * 1.3) * k);
            Vec3 push = d > 0.1 ? new Vec3(away.x, 0, away.z).normalize().scale(1.2 * k) : Vec3.ZERO;
            e.setDeltaMovement(push.x, 0.8 * k, push.z);
            e.hurtMarked = true;
        }
        ServerLevel server = (ServerLevel) level();
        // onde de choc à plat sur le sol, éclats de roche projetés, nuage de poussière sous les pattes
        server.sendParticles(com.ultracraft.weapon.ModParticles.STOMP_WAVE.get(), c.x, getY() + 0.12, c.z, 0, radius, 0, 0, 1.0);
        for (int i = 0; i < 36; i++) {
            double a = random.nextDouble() * Math.PI * 2, s = 0.15 + random.nextDouble() * 0.35;
            server.sendParticles(com.ultracraft.weapon.ModParticles.STOMP_DEBRIS.get(), c.x + Math.cos(a) * 1.5, getY() + 0.3,
                    c.z + Math.sin(a) * 1.5, 0, Math.cos(a) * s, 0.45 + random.nextDouble() * 0.45, Math.sin(a) * s, 1.0);
        }
        server.sendParticles(com.ultracraft.weapon.ModParticles.STOMP_DUST.get(), c.x, getY() + 0.5, c.z, 8, 1.5, 0.2, 1.5, 0.05);
        playSound(SoundEvents.GENERIC_EXPLODE.value(), 5F, 0.6F);
        playSound(SoundEvents.ANVIL_LAND, 3F, 0.5F);
    }

    /** Onde de choc qui s'élargit au ras du sol (t de 0 à 1). */
    private void stompRing(double t) {
        Vec3 c = stompCenter();
        double r = 1 + t * rage(STOMP_RADIUS, STOMP_RADIUS * 1.3);
        ServerLevel server = (ServerLevel) level();
        int n = (int) (3 + r * 0.7);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + random.nextDouble() * 0.5) / n;
            double x = c.x + Math.cos(a) * r, z = c.z + Math.sin(a) * r;
            // poussière soulevée par le front de l'onde, poussée vers l'extérieur
            server.sendParticles(com.ultracraft.weapon.ModParticles.STOMP_DUST.get(), x, getY() + 0.3, z, 0,
                    Math.cos(a) * 0.12, 0.03, Math.sin(a) * 0.12, 1.0);
        }
    }

    private void startTakeOff(int duration) {
        takeOff();
        setState(STATE_TAKEOFF, duration);
        playSound(SoundEvents.BLAZE_SHOOT, 4F, 0.5F);
    }

    /** S'envole un peu au-dessus de sa cible en la visant, réacteurs qui chauffent : le signal de la charge. */
    private void takeOffStep(LivingEntity target) {
        Vec3 aim = target.getBoundingBox().getCenter().subtract(getBoundingBox().getCenter());
        double wantedY = Math.max(target.getY(), groundUnder(position()).y) + TAKEOFF_HEIGHT;
        Vec3 v = getDeltaMovement().scale(0.8);
        setDeltaMovement(v.x, Mth.clamp((wantedY - getY()) * 0.15, -0.3, 0.9), v.z);
        faceTowards(aim, 14F);
        if (stateTicks % 5 == 0) {
            playSound(SoundEvents.ENDER_DRAGON_FLAP, 3F, 0.9F);
        }
        if (stateTicks >= stateDuration) {
            // vise où sa cible sera (un peu d'avance) et fonce tout droit, sans plus tourner
            Vec3 lead = aim.add(target.getDeltaMovement().multiply(1, 0, 1).scale(6));
            Vec3 dir = lead.normalize();
            chargeDir = new Vec3(dir.x, Mth.clamp(dir.y, -0.6, 0.4), dir.z).normalize();
            chargeHit.clear();
            playSound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 6F, 0.5F);
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 3F, 1.6F);
            Vec3 back = getBoundingBox().getCenter().subtract(chargeDir.scale(4));
            ((ServerLevel) level()).sendParticles(ParticleTypes.EXPLOSION, back.x, back.y, back.z, 2, 0.5, 0.5, 0.5, 0);
            setState(STATE_CHARGE, CHARGE_MAX_TICKS);
        }
    }

    /** La charge : ligne droite, très vite ; percute tout ce qu'il traverse, jusqu'à dépasser sa cible. */
    private void chargeStep(LivingEntity target) {
        if (stateTicks > 1 && (horizontalCollision || verticalCollision && chargeDir.y < -0.1)) {
            crash();
            return;
        }
        setDeltaMovement(chargeDir.scale(rage(CHARGE_SPEED, CHARGE_SPEED * 1.15)));
        faceTowards(chargeDir, 90F);
        jetParticles(com.ultracraft.weapon.ModParticles.JET_FLAME.get(), 8, 0.0);
        jetParticles(ParticleTypes.LARGE_SMOKE, 2, 0.0);
        AABB sweep = getBoundingBox().inflate(1.5).expandTowards(getDeltaMovement());
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, sweep, e -> canHit(e) && !chargeHit.contains(e.getId()))) {
            chargeHit.add(e.getId());
            e.hurt(damageSources().mobAttack(this), (float) rage(CHARGE_DAMAGE, CHARGE_DAMAGE * 1.3));
            Vec3 push = new Vec3(chargeDir.x, 0, chargeDir.z).normalize().scale(2.5);
            e.setDeltaMovement(push.x, 0.9, push.z);
            e.hurtMarked = true;
            playSound(SoundEvents.GENERIC_EXPLODE.value(), 3F, 1.3F);
        }
        double ahead = target.getBoundingBox().getCenter().subtract(getBoundingBox().getCenter()).dot(chargeDir);
        if (ahead < -CHARGE_OVERSHOOT || stateTicks >= stateDuration) {
            endCharge();
        }
    }

    /** Fin de la charge en l'air : enragé il fait demi-tour et recharge, sinon il se pose. */
    private void endCharge() {
        chargesLeft--;
        if (chargesLeft > 0) {
            startTakeOff(TAKEOFF_CHAIN);
            return;
        }
        chargeCooldown = (int) rage(CHARGE_COOLDOWN, CHARGE_COOLDOWN * 0.55);
        pendingRecover = RECOVER_TICKS;
        setState(STATE_LANDING, LANDING_MAX);
    }

    /** Charge finie dans un mur ou le sol : explosion (sans casser de blocs), puis sonné au sol. */
    private void crash() {
        Vec3 at = getBoundingBox().getCenter().add(chargeDir.scale(3));
        level().explode(this, at.x, at.y, at.z, (float) rage(CRASH_EXPLOSION, CRASH_EXPLOSION * 1.25), Level.ExplosionInteraction.NONE);
        ((ServerLevel) level()).sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        playSound(SoundEvents.ENDER_DRAGON_HURT, 5F, 0.7F);
        setDeltaMovement(chargeDir.scale(-0.4).add(0, 0.2, 0));
        chargesLeft = 0;
        chargeCooldown = (int) rage(CHARGE_COOLDOWN, CHARGE_COOLDOWN * 0.55);
        land();
        setXRot(0);
        setState(STATE_RECOVER, CRASH_STUN);
    }

    /** Freine en planant et redescend se poser. */
    private void landingStep() {
        Vec3 v = getDeltaMovement();
        setDeltaMovement(v.x * 0.88, Math.max(v.y - 0.08, -1.2), v.z * 0.88);
        Vec3 flat = new Vec3(v.x, 0, v.z);
        if (flat.lengthSqr() > 1e-3) {
            faceTowards(flat, 6F);
        }
        setXRot(Mth.approachDegrees(getXRot(), 0F, 6F));
        if (stateTicks % 6 == 0) {
            playSound(SoundEvents.ENDER_DRAGON_FLAP, 2F, 1.0F);
        }
        if (onGround() || stateTicks >= stateDuration) {
            land();
            setXRot(0);
            if (onGround()) {
                playSound(SoundEvents.RAVAGER_STEP, 5F, 0.4F);
                ((ServerLevel) level()).sendParticles(ParticleTypes.CLOUD, getX(), getY() + 0.2, getZ(), 30, 3, 0.1, 3, 0.05);
            }
            setState(STATE_RECOVER, pendingRecover);
            pendingRecover = RECOVER_TICKS;
        }
    }

    /** Immobile un moment au sol : c'est le moment de le frapper. */
    private void recoverStep() {
        stopWalking();
        setXRot(0);
        if (stateTicks >= stateDuration) {
            setState(isFlying() ? STATE_LANDING : STATE_STALK, LANDING_MAX);
        }
    }

    /** Dégâts d'un parry de sa charge, vitesse à laquelle il est renvoyé, et temps sonné. */
    private static final float PARRY_DAMAGE = 30F;
    private static final double PARRY_KNOCKBACK = 1.6;
    private static final int PARRY_STUN = 60;

    /** Il charge sur ce joueur : V1 peut le parry d'un coup de poing. */
    public boolean canBeParriedBy(Player player) {
        if (isVehicle() || getState() != STATE_CHARGE) {
            return false;
        }
        Vec3 toPlayer = player.position().subtract(position());
        return getDeltaMovement().dot(toPlayer) > 0; // il vient vers lui
    }

    /** Parry : sa charge est stoppée net, il est renvoyé où vise le joueur, blessé, retombe et reste sonné. */
    public void parry(Player player, Vec3 look) {
        chargeHit.add(player.getId());
        chargesLeft = 0;
        chargeCooldown = (int) rage(CHARGE_COOLDOWN, CHARGE_COOLDOWN * 0.55);
        hurt(damageSources().playerAttack(player), PARRY_DAMAGE);
        setDeltaMovement(look.scale(PARRY_KNOCKBACK).add(0, 0.6, 0));
        hasImpulse = true;
        hurtMarked = true;
        setXRot(-30F);
        pendingRecover = PARRY_STUN;
        setState(STATE_LANDING, LANDING_MAX);
        ServerLevel server = (ServerLevel) level();
        Vec3 c = getBoundingBox().getCenter();
        server.sendParticles(ParticleTypes.CRIT, c.x, c.y, c.z, 60, 2, 1.5, 2, 0.8);
        server.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 4, 1.5, 1, 1.5, 0);
        playSound(SoundEvents.ANVIL_LAND, 4F, 0.6F);
        playSound(SoundEvents.ENDER_DRAGON_HURT, 5F, 0.8F);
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

    /**
     * Vol stationnaire : les ailes-réacteurs sont tournées vers le bas, les flammes partent vers le bas depuis
     * le bout des ailes tel qu'il est dessiné ; près du sol, le souffle soulève de la poussière.
     */
    private void hoverJets() {
        Vec3 v = getDeltaMovement();
        float yaw = yBodyRot * Mth.DEG_TO_RAD;
        Vec3 side = new Vec3(Mth.cos(yaw), 0, Mth.sin(yaw));
        Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        double r = NOZZLE_RING / 16.0 * MODEL_SCALE;
        for (Vec3 tip : hoverTips) {
            if (tip == null) {
                continue;
            }
            for (int n = 0; n < 4; n++) {
                Vec3 p = tip;
                if (n > 0) {
                    double a = Math.PI / 2 + (n - 1) * (Math.PI * 2 / 3); // triangle autour du bout de l'aile
                    p = tip.add(side.scale(Math.cos(a) * r)).add(fwd.scale(Math.sin(a) * r));
                }
                for (int i = 0; i < 2; i++) {
                    level().addParticle(com.ultracraft.weapon.ModParticles.JET_FLAME.get(), p.x, p.y, p.z,
                            v.x * 0.5 + (random.nextDouble() - 0.5) * 0.08,
                            -0.7 - random.nextDouble() * 0.3 + Math.min(0, v.y),
                            v.z * 0.5 + (random.nextDouble() - 0.5) * 0.08);
                }
            }
            if (tickCount % 2 == 0) {
                int ground = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                        Mth.floor(tip.x), Mth.floor(tip.z));
                double h = tip.y - ground;
                if (h > 0 && h < 8) {
                    for (int i = 0; i < 4; i++) {
                        double a = random.nextDouble() * Math.PI * 2;
                        double s = 0.25 + (8 - h) * 0.04;
                        level().addParticle(ParticleTypes.CLOUD, tip.x, ground + 0.15, tip.z, Math.cos(a) * s, 0.02, Math.sin(a) * s);
                    }
                }
            }
        }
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
    /**
     * Comme un cheval, mais il faut d'abord le dompter : à bout de forces, une pomme d'or l'apprivoise. Ensuite
     * son maître lui met une selle (clic droit avec), l'enlève (accroupi, main vide) et le monte (main vide).
     * La viande ou une pomme d'or le soignent. En créatif, on peut monter n'importe quel Astrévore.
     */
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        boolean server = !level().isClientSide;
        boolean golden = stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE);
        if (!isTamed() && getState() == STATE_SUBDUED && golden) {
            if (server) {
                stack.consume(1, player);
                tame(player);
            }
            return InteractionResult.sidedSuccess(!server);
        }
        if (isTamed() && (golden || stack.is(ItemTags.MEAT)) && getHealth() < getMaxHealth()) {
            if (server) {
                heal(golden ? GOLDEN_HEAL : MEAT_HEAL);
                stack.consume(1, player);
                playSound(SoundEvents.GENERIC_EAT, 3F, 0.6F);
                Vec3 c = getBoundingBox().getCenter();
                ((ServerLevel) level()).sendParticles(ParticleTypes.HEART, c.x, c.y + 1.5, c.z, 5, 2, 1, 2, 0.1);
            }
            return InteractionResult.sidedSuccess(!server);
        }
        if (isTamed() && isOwnedBy(player) && stack.is(Items.SADDLE) && !isSaddled()) {
            if (server) {
                entityData.set(SADDLED, true);
                stack.consume(1, player);
                playSound(SoundEvents.HORSE_SADDLE, 2F, 0.8F);
            }
            return InteractionResult.sidedSuccess(!server);
        }
        if (hand != InteractionHand.MAIN_HAND || isVehicle() || !stack.isEmpty()) {
            return super.mobInteract(player, hand);
        }
        if (player.isSecondaryUseActive()) {
            if (!isSaddled() || !isOwnedBy(player)) {
                return super.mobInteract(player, hand);
            }
            if (server) { // accroupi, main vide : on lui retire sa selle
                entityData.set(SADDLED, false);
                spawnAtLocation(Items.SADDLE, 1);
                playSound(SoundEvents.HORSE_SADDLE, 2F, 0.6F);
            }
            return InteractionResult.sidedSuccess(!server);
        }
        if (player.isCreative() || isOwnedBy(player) && isSaddled()) {
            if (server) {
                following = false;
                setTarget(null);
                player.startRiding(this);
            }
            return InteractionResult.sidedSuccess(!server);
        }
        if (server) { // pourquoi on ne peut pas le monter
            String why = !isTamed() ? (getState() == STATE_SUBDUED ? "astrevore_subdued" : "astrevore_wild")
                    : isOwnedBy(player) ? "astrevore_needs_saddle" : "astrevore_not_yours";
            player.displayClientMessage(Component.translatable("message.ultracraft." + why), true);
        }
        return InteractionResult.sidedSuccess(!server);
    }

    @Override
    public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof Player player ? player : null;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            int serial = entityData.get(SERIAL);
            if (serial != lastSerial) {
                lastSerial = serial;
                clientStateTicks = 0;
            } else {
                clientStateTicks++;
            }
            // marche : distance parcourue au sol (fait avancer le cycle des pattes, sans qu'elles glissent)
            double moved = Math.sqrt((getX() - xo) * (getX() - xo) + (getZ() - zo) * (getZ() - zo));
            walkDistO = walkDist;
            walkAmountO = walkAmount;
            if (!isFlying()) {
                walkDist += (float) moved;
            }
            walkAmount += ((!isFlying() && moved > 0.03 ? 1F : 0F) - walkAmount) * 0.2F;
            // vol stationnaire : presque pas d'avancée (un peu d'écart entre l'entrée et la sortie, pour ne pas clignoter)
            double flat = Math.sqrt((getX() - xo) * (getX() - xo) + (getZ() - zo) * (getZ() - zo));
            if (!isFlying()) {
                hovering = false;
            } else if (getState() == STATE_TAKEOFF && !isVehicle()) {
                hovering = true;
            } else if (hovering ? flat > 0.4 : flat < 0.2) {
                hovering = !hovering;
            }
            // il penche dans les virages, d'autant plus qu'il tourne vite, et du côté où il glisse
            // (la glissade n'est connue que chez le cavalier : les autres voient juste les virages)
            rollO = roll;
            float turn = Mth.wrapDegrees(yBodyRot - yBodyRotO);
            float wanted = isFlying()
                    ? Mth.clamp(turn * BANK_FACTOR - (float) (slide / com.ultracraft.flight.DragonFlight.SLIDE_SPEED) * SLIDE_BANK,
                            -MAX_BANK, MAX_BANK)
                    : 0F;
            roll += (wanted - roll) * 0.15F;
            subduedO = subdued;
            subdued += ((getState() == STATE_SUBDUED ? 1F : 0F) - subdued) * 0.08F; // s'effondre lentement
            barrelStep();
            flightMotion();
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
        if (hovering && hoverTips[0] != null && hoverTipsTick >= tickCount - 2) {
            hoverJets();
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

    /** Roulis du corps : inclinaison des virages plus le tonneau des esquives. */
    public float getViewRoll(float partialTick) {
        return getBankRoll(partialTick) + Mth.lerp(partialTick, barrelO, barrel);
    }

    /** Inclinaison des virages seule (la caméra la suit, pas le tonneau : ce serait à donner le tournis). */
    public float getBankRoll(float partialTick) {
        return Mth.lerp(partialTick, rollO, roll);
    }

    // ---- côté client : mouvement du vol (lissé), qui anime le cou, la queue et les pattes au rendu
    /** Virage et variation du tangage (degrés par tick), vitesse (blocs par tick) et accélération. */
    public float flightTurn, flightTurnO, flightPitchRate, flightPitchRateO;
    public float flightSpeed, flightSpeedO, flightAccel, flightAccelO;
    /** Queue : chaque segment reprend le virage / tangage du précédent un peu plus tard (elle suit la trajectoire). */
    public final float[] tailTurn = new float[6], tailTurnO = new float[6];
    public final float[] tailPitch = new float[6], tailPitchO = new float[6];

    private void flightMotion() {
        flightTurnO = flightTurn;
        flightPitchRateO = flightPitchRate;
        flightSpeedO = flightSpeed;
        flightAccelO = flightAccel;
        float turn = isFlying() ? Mth.wrapDegrees(yBodyRot - yBodyRotO) : 0F;
        float pitchRate = isFlying() ? getXRot() - xRotO : 0F;
        float speed = (float) Math.sqrt((getX() - xo) * (getX() - xo) + (getY() - yo) * (getY() - yo)
                + (getZ() - zo) * (getZ() - zo));
        flightTurn += (turn - flightTurn) * 0.3F;
        flightPitchRate += (pitchRate - flightPitchRate) * 0.3F;
        float accel = speed - flightSpeed;
        flightSpeed += (speed - flightSpeed) * 0.3F;
        flightAccel += (accel - flightAccel) * 0.25F;
        for (int i = 0; i < tailTurn.length; i++) {
            tailTurnO[i] = tailTurn[i];
            tailPitchO[i] = tailPitch[i];
            tailTurn[i] += ((i == 0 ? flightTurn : tailTurnO[i - 1]) - tailTurn[i]) * 0.4F;
            tailPitch[i] += ((i == 0 ? flightPitchRate : tailPitchO[i - 1]) - tailPitch[i]) * 0.4F;
        }
    }

    /** Tonneau (côté client) : lancé par une esquive, la sienne ou celle annoncée par le serveur. */
    private void barrelStep() {
        int dodge = entityData.get(DODGE);
        if (dodge != lastDodgeSync) {
            boolean first = lastDodgeSync == Integer.MIN_VALUE;
            lastDodgeSync = dodge;
            if (!first) {
                if (skipDodgeSync) {
                    skipDodgeSync = false;
                } else {
                    startBarrel(dodge % 2 == 1 ? 1 : -1);
                }
            }
        }
        barrelO = barrel;
        if (barrelPending) {
            barrelPending = false;
            barrelO = 0F;
            barrelTicks = 1;
            barrel = barrelAngle();
        } else if (barrelTicks > 0) {
            if (barrelTicks >= BARREL_TICKS) {
                barrelTicks = 0; // tour complet : 360° = 0°, on repart de zéro sans à-coup
                barrel = 0F;
                barrelO = 0F;
            } else {
                barrelTicks++;
                barrel = barrelAngle();
            }
        }
    }

    private void startBarrel(int dir) {
        barrelDir = dir;
        barrelPending = true;
    }

    /** Démarre doucement, tourne vite au milieu et ralentit pour se remettre à plat. */
    private float barrelAngle() {
        float x = barrelTicks / (float) BARREL_TICKS;
        return barrelDir * 360F * x * x * (3F - 2F * x);
    }

    /** Côté serveur : le cavalier a esquivé, on l'annonce à tous les joueurs qui voient le dragon. */
    public void syncDodge(boolean right) {
        entityData.set(DODGE, (entityData.get(DODGE) / 2 + 1) * 2 + (right ? 1 : 0));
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
        if (riderCruise && forward >= 0F) {
            forward = 1F; // croisière : comme si avancer restait enfoncé
        }
        if (dodgeCooldown > 0) {
            dodgeCooldown--;
        }
        double speed = v.length();
        float turn = com.ultracraft.flight.DragonFlight.turnRate(speed);
        float yawBefore = getYRot(), pitchBefore = getXRot();
        setYRot(Mth.approachDegrees(getYRot(), rider.getYRot(), onGround() ? 10F : turn));
        yBodyRot = getYRot();
        yHeadRot = getYRot();
        if (onGround() && !riderUp) {
            // posé : il avance lentement (pas encore d'animation de marche)
            setXRot(0);
            riderCruise = false;
            riderDodge = 0;
            dodgeTicks = 0;
            slide = 0;
            Vec3 want = Vec3.directionFromRotation(0, getYRot()).scale(forward * 0.25);
            setDeltaMovement(want.x, v.y - 0.08, want.z);
            move(MoverType.SELF, getDeltaMovement());
            calculateEntityAnimation(false);
            return;
        }
        // le nez suit le regard du cavalier (un peu en retard)
        setXRot(com.ultracraft.flight.DragonFlight.approachNose(getXRot(), rider.getXRot(), turn));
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
        // le vol lui-même (partagé avec les ailes du joueur), avec en plus l'élan de la ligne droite :
        // poussée multipliée et vitesse max relevée
        double thrustScale = 1 + (straightTicks >= STRAIGHT_KICK ? 1 : 0) + straight * STRAIGHT_THRUST_BONUS;
        v = com.ultracraft.flight.DragonFlight.step(v, getXRot(), getYRot(), forward, riderUp, riderBoost, thrustScale,
                Mth.lerp(straight, com.ultracraft.flight.DragonFlight.MAX_FLY_SPEED, STRAIGHT_MAX_SPEED));
        setDeltaMovement(v);
        // glissade (gauche / droite) et esquive : un pas de côté qui ne touche pas à l'élan
        slide = com.ultracraft.flight.DragonFlight.slide(slide, rider.xxa);
        if (riderDodge != 0) {
            if (dodgeCooldown == 0) {
                startDodge(riderDodge);
            }
            riderDodge = 0;
        }
        double sideways = slide; // positif : vers la gauche (comme les touches)
        if (dodgeTicks > 0) {
            sideways -= dodgeDir * DODGE_SPEED * dodgeTicks / DODGE_TICKS; // vite au début, puis ralentit
            dodgeTicks--;
        }
        float yawRad = getYRot() * Mth.DEG_TO_RAD;
        boolean meteor = isMeteor();
        move(MoverType.SELF, v.add(Mth.cos(yawRad) * sideways, 0, Mth.sin(yawRad) * sideways));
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

    /**
     * Esquive (client du cavalier) : grand écart sur le côté avec un tonneau, coup d'aile et jet des
     * réacteurs vers l'extérieur. Le serveur l'annonce aux autres joueurs pour qu'ils voient le tonneau.
     */
    private void startDodge(int dir) {
        dodgeTicks = DODGE_TICKS;
        dodgeDir = dir;
        dodgeCooldown = DODGE_COOLDOWN;
        startBarrel(dir);
        skipDodgeSync = true;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new com.ultracraft.network.DragonDodgePayload(dir > 0));
        level().playLocalSound(getX(), getY(), getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 2.5F, 1.4F, false);
        float yawRad = getYRot() * Mth.DEG_TO_RAD;
        Vec3 away = new Vec3(Mth.cos(yawRad), 0, Mth.sin(yawRad)).scale(dir * 0.6); // côté opposé à l'esquive
        for (boolean left : new boolean[] { true, false }) {
            for (Vec3 p : nozzles(left)) {
                for (int i = 0; i < 5; i++) {
                    level().addParticle(com.ultracraft.weapon.ModParticles.JET_FLAME.get(), p.x, p.y, p.z,
                            away.x + (random.nextDouble() - 0.5) * 0.2, (random.nextDouble() - 0.5) * 0.2,
                            away.z + (random.nextDouble() - 0.5) * 0.2);
                }
            }
        }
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
        entityData.get(OWNER).ifPresent(id -> tag.putUUID("Owner", id));
        tag.putBoolean("Saddled", isSaddled());
        tag.putBoolean("Subdued", getState() == STATE_SUBDUED);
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
            if (getState() == STATE_IDLE) {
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
        if (source.getEntity() instanceof Player player && isOwnedBy(player)) {
            return false; // ni son maître (pas de coup de griffe malheureux en volant à côté de lui)
        }
        return super.hurt(source, amount);
    }

    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        inHurt = true;
        hurtBypasses = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY); // /kill, le vide : pas de répit
        try {
            super.actuallyHurt(source, amount);
        } finally {
            inHurt = false;
        }
    }

    /** Sauvage, le coup qui le ferait passer sous 1/9 de sa vie l'y arrête net : il s'effondre au lieu de mourir. */
    @Override
    public void setHealth(float health) {
        if (inHurt && !hurtBypasses && !level().isClientSide && !isTamed() && getState() != STATE_SUBDUED) {
            float threshold = getMaxHealth() * SUBDUE_HEALTH;
            if (getHealth() > threshold && health <= threshold) {
                super.setHealth(threshold);
                subdue();
                return;
            }
        }
        super.setHealth(health);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    /** Sa selle tombe avec son butin. */
    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {
        super.dropCustomDeathLoot(level, source, recentlyHit);
        if (isSaddled()) {
            spawnAtLocation(Items.SADDLE);
        }
    }

    /** Apprivoisé, il reste en mode paisible et n'empêche pas de dormir. */
    @Override
    protected boolean shouldDespawnInPeaceful() {
        return !isTamed();
    }

    @Override
    public boolean isPreventingPlayerRest(Player player) {
        return !isTamed();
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
            entityData.set(OWNER, Optional.of(tag.getUUID("Owner")));
        }
        entityData.set(SADDLED, tag.getBoolean("Saddled"));
        if (tag.getBoolean("Subdued") && !isTamed()) {
            setState(STATE_SUBDUED, 0);
            bossEvent.setColor(BossEvent.BossBarColor.WHITE);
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
    /** Vol stationnaire : ailes-réacteurs tournées vers le bas. */
    public static final RawAnimation HOVER = RawAnimation.begin().thenLoop("animation.astrevore.fly_ups");

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 8, state -> {
            state.getController().setAnimationSpeed(getState() == STATE_CHARGE ? 2.0 : getState() == STATE_TAKEOFF ? 1.5 : 1.0);
            return state.setAndContinue(isFlying() ? (hovering ? HOVER : FLY) : IDLE);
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
