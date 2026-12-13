package com.ultracraft.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ultracraft.Ultracraft;
import com.ultracraft.movement.V1Movement;
import com.ultracraft.network.CannonballPayload;
import com.ultracraft.network.ChargedShotPayload;
import com.ultracraft.network.SelectWeaponPayload;
import com.ultracraft.network.FreezeRocketsPayload;
import com.ultracraft.network.MountRocketPayload;
import com.ultracraft.network.ShootPayload;
import com.ultracraft.network.SpinShotPayload;
import com.ultracraft.network.ThrowCoinPayload;
import com.ultracraft.weapon.V1Weapons;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Armes de V1 côté client : touche 1 / molette pour sortir le revolver, clic gauche pour tirer,
 * clic droit maintenu pour charger le laser. Dessine aussi les lasers.
 */
@EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
public final class WeaponClient {
    /** Durée d'affichage d'un laser (millisecondes). */
    private static final long LASER_MS = 300;

    private static int selected = V1Weapons.NONE;
    /** Variante du revolver choisie (gardée quand on range l'arme). */
    private static int variant = V1Weapons.REVOLVER_PIERCER;
    /** Variante du lance-roquette choisie (bleu, vert ou rouge). */
    private static int rocketVariant = V1Weapons.ROCKET_FREEZEFRAME;
    /** Lance-roquette vert : charge du boulet (clic droit maintenu) et temps avant le suivant. */
    private static int cannonCharge;
    private static int cannonCooldown;
    private static int shootCooldown;
    private static int laserCooldown;
    /** Ticks de charge du laser (clic droit maintenu), 0 si pas en train de charger. */
    private static int charge;
    /** Marksman : pièces disponibles (prévision du compteur du serveur), recharge et lancer. */
    private static int coins = V1Weapons.MAX_COINS;
    private static int coinRecharge;
    private static int coinCooldown;
    private static boolean useWasDown;
    private static final Map<Integer, Integer> REMOTE_WEAPON = new HashMap<>();
    private static final Map<Integer, Integer> REMOTE_VARIANT = new HashMap<>();
    private static final List<Laser> LASERS = new ArrayList<>();
    /** Tick (du joueur local) du dernier tir, pour l'animation de tir. */
    private static Integer shotTick;
    /** Tick du début de la dernière prise en main du revolver (joueur local). */
    private static Integer equipTick;
    /** 3e revolver : ticks passés à faire tourner le barillet (clic droit maintenu). */
    private static int spin;
    /** Lance-roquette : temps avant la prochaine roquette, gel en cours et jauge de gel (comme le serveur). */
    private static int rocketCooldown;
    private static boolean freezing;
    /** Jauge vidée pendant que le clic droit était maintenu : rien jusqu'à ce qu'on le relâche. */
    private static boolean altLocked;
    private static int freezeEnergy = V1Weapons.FREEZE_MAX_TICKS * V1Weapons.FREEZE_RECHARGE_RATE;
    /** Avancement du tour en cours du 3e revolver (0 à 1), pour le bruit à chaque tour. */
    private static float spinTurn;
    /** Tick (du joueur local) du dernier lancer de pièce, pour l'animation du pouce. */
    private static Integer coinTick;

    private record Laser(Vec3 from, Vec3 to, long startMs) {
    }

    private WeaponClient() {
    }

    /** Arme sortie par le joueur local. */
    public static int selected() {
        return selected;
    }

    /** Arme sortie par un joueur (local ou non). */
    public static int weaponOf(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            return selected;
        }
        return REMOTE_WEAPON.getOrDefault(player.getId(), V1Weapons.NONE);
    }

    /** Variante de l'arme d'un joueur (local ou non). */
    public static int variantOf(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            return currentVariant();
        }
        return REMOTE_VARIANT.getOrDefault(player.getId(), V1Weapons.REVOLVER_PIERCER);
    }

    /** Tick du début du dernier tir du joueur (seulement le joueur local pour l'instant), ou null. */
    public static Integer shotStartTick(Player player) {
        Minecraft mc = Minecraft.getInstance();
        return player == mc.player ? shotTick : null;
    }

    /** Charge du laser du joueur, de 0 à 1 (seulement le joueur local). */
    public static float chargeProgress(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (player != mc.player || charge <= 0) {
            return 0F;
        }
        return Math.min(1F, charge / (float) V1Weapons.CHARGE_TICKS);
    }

    /** Tick du début de la dernière prise en main du revolver (joueur local), ou null. */
    public static Integer equipStartTick(Player player) {
        Minecraft mc = Minecraft.getInstance();
        return player == mc.player ? equipTick : null;
    }

    /** Barillet du 3e revolver en train de tourner : de 0 à 1 (joueur local seulement). */
    public static float spinProgress(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (player != mc.player || spin <= 0) {
            return 0F;
        }
        return Math.min(1F, spin / (float) V1Weapons.SPIN_TICKS);
    }

    /** Tick du début du dernier lancer de pièce du joueur (seulement le joueur local), ou null. */
    public static Integer coinStartTick(Player player) {
        Minecraft mc = Minecraft.getInstance();
        return player == mc.player ? coinTick : null;
    }

    /** Variante de l'arme sortie. */
    private static int currentVariant() {
        return selected == V1Weapons.ROCKET_LAUNCHER ? rocketVariant : variant;
    }

    private static void markEquip() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            equipTick = player.tickCount;
        }
    }

    private static void markShot() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            shotTick = player.tickCount;
        }
    }

    private static boolean isV1(Player player) {
        return V1Movement.isV1(ClientTransformationData.get(player.getId())) && !player.isSpectator();
    }

    private static void select(int weapon) {
        if (weapon == selected) {
            return;
        }
        selected = weapon;
        charge = 0;
        cannonCharge = 0;
        if (weapon != V1Weapons.NONE) {
            markEquip();
        }
        PacketDistributor.sendToServer(new SelectWeaponPayload(weapon, currentVariant()));
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            selected = V1Weapons.NONE;
            charge = 0;
            shotTick = null;
            freezing = false;
            freezeEnergy = V1Weapons.FREEZE_MAX_TICKS * V1Weapons.FREEZE_RECHARGE_RATE;
            coinTick = null;
            spin = 0;
            cannonCharge = 0;
            cannonCooldown = 0;
            equipTick = null;
            REMOTE_WEAPON.clear();
            REMOTE_VARIANT.clear();
            return;
        }
        if (!isV1(player)) {
            if (selected != V1Weapons.NONE) {
                select(V1Weapons.NONE);
            }
            return;
        }
        // Touche B : monter sur la roquette la plus proche / en descendre
        while (ModKeyMappings.MOUNT_ROCKET.consumeClick()) {
            PacketDistributor.sendToServer(MountRocketPayload.INSTANCE);
        }
        // Touche 1 : sortir / ranger le revolver (avant que Minecraft ne s'en serve pour la barre d'objets)
        while (mc.options.keyHotbarSlots[0].consumeClick()) {
            select(selected == V1Weapons.REVOLVER ? V1Weapons.NONE : V1Weapons.REVOLVER);
        }
        // Touche 2 : sortir / ranger le lance-roquette
        while (mc.options.keyHotbarSlots[1].consumeClick()) {
            select(selected == V1Weapons.ROCKET_LAUNCHER ? V1Weapons.NONE : V1Weapons.ROCKET_LAUNCHER);
        }
        // Touche E (inventaire) avec une arme sortie : change de variante au lieu d'ouvrir l'inventaire
        while ((selected == V1Weapons.REVOLVER || selected == V1Weapons.ROCKET_LAUNCHER)
                && mc.options.keyInventory.consumeClick()) {
            if (selected == V1Weapons.REVOLVER) {
                variant = (variant + 1) % V1Weapons.REVOLVER_VARIANTS;
            } else {
                rocketVariant = (rocketVariant + 1) % V1Weapons.ROCKET_VARIANTS;
            }
            charge = 0;
            spin = 0;
            cannonCharge = 0;
            markEquip();
            PacketDistributor.sendToServer(new SelectWeaponPayload(selected, currentVariant()));
            player.playSound(SoundEvents.ARMOR_EQUIP_IRON.value(), 0.6F, 1.4F);
        }
        if (shootCooldown > 0) {
            shootCooldown--;
        }
        if (rocketCooldown > 0) {
            rocketCooldown--;
        }
        if (cannonCooldown > 0) {
            cannonCooldown--;
        }
        if (laserCooldown > 0) {
            laserCooldown--;
        }

        // Pièces du Marksman : recharge une par une
        if (coins < V1Weapons.MAX_COINS && ++coinRecharge >= V1Weapons.COIN_RECHARGE_TICKS) {
            coins++;
            coinRecharge = 0;
        }
        if (coinCooldown > 0) {
            coinCooldown--;
        }
        boolean useDown = mc.screen == null && mc.options.keyUse.isDown();
        boolean marksman = selected == V1Weapons.REVOLVER && variant == V1Weapons.REVOLVER_MARKSMAN;
        // Marksman : chaque clic droit lance une pièce
        if (marksman && useDown && !useWasDown && coins > 0 && coinCooldown <= 0) {
            if (coins == V1Weapons.MAX_COINS) {
                coinRecharge = 0;
            }
            coins--;
            coinCooldown = V1Weapons.COIN_THROW_COOLDOWN_TICKS;
            PacketDistributor.sendToServer(ThrowCoinPayload.INSTANCE);
            coinTick = player.tickCount;
        }
        useWasDown = useDown;

        // Lance-roquette bleu : clic droit maintenu = les roquettes restent figées en l'air ;
        // rouge : jet d'essence. Les deux vident la même jauge.
        boolean rocketOut = selected == V1Weapons.ROCKET_LAUNCHER;
        int freezeMax = V1Weapons.FREEZE_MAX_TICKS * V1Weapons.FREEZE_RECHARGE_RATE;
        if (!useDown) {
            altLocked = false;
        }
        boolean canStart = freezing ? freezeEnergy > 0 : freezeEnergy >= V1Weapons.ALT_RESTART_ENERGY;
        boolean wantFreeze = rocketOut && rocketVariant != V1Weapons.ROCKET_SRS && useDown && !altLocked && canStart;
        if (freezing && !wantFreeze && useDown && freezeEnergy <= 0) {
            altLocked = true; // jauge vide : il faut relâcher le clic droit
        }
        if (wantFreeze != freezing) {
            freezing = wantFreeze;
            PacketDistributor.sendToServer(new FreezeRocketsPayload(freezing));
        }
        if (freezing) {
            int drain = rocketVariant == V1Weapons.ROCKET_FIRESTARTER ? V1Weapons.GAS_DRAIN : V1Weapons.FREEZE_RECHARGE_RATE;
            freezeEnergy = Math.max(0, freezeEnergy - drain);
        } else if (freezeEnergy < freezeMax) {
            freezeEnergy++;
        }

        // Lance-roquette vert : clic droit maintenu = charge du boulet, tir au relâchement
        if (rocketOut && rocketVariant == V1Weapons.ROCKET_SRS && useDown && cannonCooldown <= 0) {
            if (cannonCharge < V1Weapons.CANNON_CHARGE_TICKS) {
                cannonCharge++;
                if (cannonCharge == V1Weapons.CANNON_CHARGE_TICKS) {
                    player.playSound(SoundEvents.BEACON_ACTIVATE, 0.4F, 1.4F);
                }
            }
        } else if (cannonCharge > 0) {
            if (cannonCharge >= V1Weapons.CANNON_MIN_CHARGE && rocketOut && rocketVariant == V1Weapons.ROCKET_SRS) {
                PacketDistributor.sendToServer(new CannonballPayload(cannonCharge));
                markShot();
                cannonCooldown = V1Weapons.CANNON_COOLDOWN_TICKS;
            }
            cannonCharge = 0;
        }

        // 3e revolver : clic droit maintenu = le barillet tourne, au relâchement tir qui rebondit
        boolean sharpshooter = selected == V1Weapons.REVOLVER && variant == V1Weapons.REVOLVER_SHARPSHOOTER;
        if (sharpshooter && useDown) {
            if (spin > 0) {
                // un petit « whoosh » à chaque tour, de plus en plus aigu et rapproché
                float p = Math.min(1F, spin / (float) V1Weapons.SPIN_TICKS);
                spinTurn += WeaponRenderer.spinSpeed(p) / 20F;
                if (spinTurn >= 1F) {
                    spinTurn -= (float) Math.floor(spinTurn);
                    player.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.12F, 1.4F + 0.6F * p);
                }
            }
            if (laserCooldown <= 0 && spin < V1Weapons.SPIN_TICKS) {
                spin++;
                // un petit clic à chaque rebond gagné
                if (V1Weapons.spinBounces(spin) != V1Weapons.spinBounces(spin - 1) || spin == V1Weapons.SPIN_MIN_TICKS) {
                    player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.3F, 1.2F + 0.2F * V1Weapons.spinBounces(spin));
                }
            }
        } else if (spin > 0) {
            if (spin >= V1Weapons.SPIN_MIN_TICKS) {
                PacketDistributor.sendToServer(new SpinShotPayload(spin));
                markShot();
                laserCooldown = V1Weapons.SPIN_COOLDOWN_TICKS;
                shootCooldown = V1Weapons.SHOOT_COOLDOWN_TICKS;
            }
            spin = 0;
            spinTurn = 0F;
        }

        // Clic droit maintenu (revolver normal) : charge du laser, tir au relâchement si la charge est pleine
        boolean holding = selected == V1Weapons.REVOLVER && !marksman && !sharpshooter && useDown;
        if (holding) {
            if (laserCooldown <= 0) {
                charge++;
                if (charge == V1Weapons.CHARGE_TICKS) {
                    player.playSound(SoundEvents.BEACON_ACTIVATE, 0.4F, 2F);
                }
            }
        } else if (charge > 0) {
            if (charge >= V1Weapons.CHARGE_TICKS) {
                PacketDistributor.sendToServer(ChargedShotPayload.INSTANCE);
                markShot();
                laserCooldown = V1Weapons.LASER_COOLDOWN_TICKS;
                shootCooldown = V1Weapons.SHOOT_COOLDOWN_TICKS;
            }
            charge = 0;
        }
    }

    /** Clic gauche / clic droit avec le revolver sorti : on remplace le comportement vanilla. */
    @SubscribeEvent
    static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || selected == V1Weapons.NONE || !isV1(player)) {
            return;
        }
        if (event.isAttack() && selected == V1Weapons.ROCKET_LAUNCHER) {
            event.setCanceled(true);
            event.setSwingHand(false);
            if (rocketCooldown <= 0) {
                rocketCooldown = V1Weapons.ROCKET_COOLDOWN_TICKS;
                PacketDistributor.sendToServer(ShootPayload.INSTANCE);
                markShot();
            }
        } else if (event.isAttack()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            if (shootCooldown <= 0 && charge == 0 && spin == 0) {
                shootCooldown = V1Weapons.SHOOT_COOLDOWN_TICKS;
                PacketDistributor.sendToServer(ShootPayload.INSTANCE);
                markShot();
            }
        } else if (event.isUseItem()) {
            event.setCanceled(true); // la charge est gérée dans le tick
            event.setSwingHand(false);
        }
    }

    /** Molette en V1 : change d'arme au lieu de la case de la barre d'objets. */
    @SubscribeEvent
    static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || !isV1(mc.player) || event.getScrollDeltaY() == 0) {
            return;
        }
        event.setCanceled(true);
        int step = event.getScrollDeltaY() > 0 ? -1 : 1;
        select(Math.floorMod(selected + step, V1Weapons.COUNT));
    }

    /** Barre de charge du laser sous le viseur, ou pièces restantes du Marksman. */
    @SubscribeEvent
    static void onRenderGui(RenderGuiEvent.Post event) {
        if (Minecraft.getInstance().options.hideGui) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        if (selected == V1Weapons.REVOLVER && variant == V1Weapons.REVOLVER_MARKSMAN) {
            // une case par pièce : dorée si disponible, la suivante se remplit pendant la recharge
            int size = 4, gap = 2;
            int total = V1Weapons.MAX_COINS * size + (V1Weapons.MAX_COINS - 1) * gap;
            int cx = g.guiWidth() / 2 - total / 2;
            int cy = g.guiHeight() / 2 + 10;
            for (int i = 0; i < V1Weapons.MAX_COINS; i++) {
                int x = cx + i * (size + gap);
                g.fill(x - 1, cy - 1, x + size + 1, cy + size + 1, 0x80000000);
                if (i < coins) {
                    g.fill(x, cy, x + size, cy + size, 0xFFFFC832);
                } else if (i == coins) {
                    int h = Math.round(size * coinRecharge / (float) V1Weapons.COIN_RECHARGE_TICKS);
                    g.fill(x, cy + size - h, x + size, cy + size, 0xFF806419);
                }
            }
            return;
        }
        if (selected == V1Weapons.ROCKET_LAUNCHER) {
            int width = 30;
            int x = g.guiWidth() / 2 - width / 2;
            int y = g.guiHeight() / 2 + 10;
            float progress;
            int color;
            if (rocketVariant == V1Weapons.ROCKET_SRS) {
                // boulet : vert qui se recharge, plus clair pendant la charge, blanc quand elle est pleine
                if (cannonCooldown > 0) {
                    progress = 1F - cannonCooldown / (float) V1Weapons.CANNON_COOLDOWN_TICKS;
                    color = 0xFF2F6B2F;
                } else if (cannonCharge > 0) {
                    progress = cannonCharge / (float) V1Weapons.CANNON_CHARGE_TICKS;
                    color = progress >= 1F ? 0xFFFFFFFF : 0xFF80FF80;
                } else {
                    progress = 1F;
                    color = 0xFF40C040;
                }
            } else {
                // jauge de gel (bleu glace) ou d'essence (orange), pleine = disponible
                progress = freezeEnergy / (float) (V1Weapons.FREEZE_MAX_TICKS * V1Weapons.FREEZE_RECHARGE_RATE);
                boolean fire = rocketVariant == V1Weapons.ROCKET_FIRESTARTER;
                color = fire ? (freezing ? 0xFFFFC040 : 0xFFFF6020) : (freezing ? 0xFFFFFFFF : 0xFF60D0FF);
            }
            g.fill(x - 1, y - 1, x + width + 1, y + 3, 0x80000000);
            g.fill(x, y, x + Math.round(width * progress), y + 2, color);
            return;
        }
        if (spin > 0) {
            // barillet : barre orange, un trait par rebond
            int width = 30;
            int x = g.guiWidth() / 2 - width / 2;
            int y = g.guiHeight() / 2 + 10;
            float progress = Math.min(1F, spin / (float) V1Weapons.SPIN_TICKS);
            g.fill(x - 1, y - 1, x + width + 1, y + 3, 0x80000000);
            int color = spin < V1Weapons.SPIN_MIN_TICKS ? 0xFF805020 : 0xFFFF9020;
            g.fill(x, y, x + Math.round(width * progress), y + 2, color);
            for (int i = 1; i < V1Weapons.SPIN_MAX_BOUNCES; i++) {
                int tx = x + Math.round(width * (i - 0.5F) / V1Weapons.SPIN_MAX_BOUNCES);
                g.fill(tx, y - 1, tx + 1, y + 3, 0xC0FFFFFF);
            }
            return;
        }
        if (charge <= 0) {
            return;
        }
        int width = 30;
        int x = g.guiWidth() / 2 - width / 2;
        int y = g.guiHeight() / 2 + 10;
        float progress = Math.min(1F, charge / (float) V1Weapons.CHARGE_TICKS);
        g.fill(x - 1, y - 1, x + width + 1, y + 3, 0x80000000);
        int color = progress >= 1F ? 0xFFFFFFFF : 0xFF4080FF;
        g.fill(x, y, x + Math.round(width * progress), y + 2, color);
    }

    // ------------------------------------------------------------------ messages du serveur

    public static void onRemoteWeapon(int entityId, int weapon, int weaponVariant) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getId() == entityId) {
            return; // notre propre arme est gérée ici
        }
        REMOTE_WEAPON.put(entityId, weapon);
        REMOTE_VARIANT.put(entityId, weaponVariant);
    }

    public static void onLaser(Vec3 from, Vec3 to) {
        LASERS.add(new Laser(from, to, Util.getMillis()));
    }

    // ------------------------------------------------------------------ dessin des lasers

    @SubscribeEvent
    static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || LASERS.isEmpty()) {
            return;
        }
        long now = Util.getMillis();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.lightning());
        PoseStack poseStack = event.getPoseStack();
        Iterator<Laser> it = LASERS.iterator();
        while (it.hasNext()) {
            Laser laser = it.next();
            float t = (now - laser.startMs) / (float) LASER_MS;
            if (t >= 1F) {
                it.remove();
                continue;
            }
            float fade = 1F - t;
            Vec3 a = laser.from.subtract(cam);
            Vec3 b = laser.to.subtract(cam);
            drawBeam(poseStack, consumer, a, b, 0.3F * fade, 0.25F, 0.55F, 1F, 0.6F * fade);
            drawBeam(poseStack, consumer, a, b, 0.1F * fade, 0.8F, 0.9F, 1F, fade);
        }
        buffers.endBatch(RenderType.lightning());
    }

    /**
     * Rayon plat tourné vers la caméra, entre deux points relatifs à la caméra (à dessiner avec
     * {@link RenderType#lightning()}, qui additionne la lumière).
     */
    public static void drawBeam(PoseStack poseStack, VertexConsumer consumer, Vec3 a, Vec3 b, float width,
                                float r, float g, float bl, float alpha) {
        Vec3 dir = b.subtract(a);
        Vec3 toCamera = a.add(b).scale(-0.5);
        Vec3 side = dir.cross(toCamera);
        if (side.lengthSqr() < 1e-8) {
            return;
        }
        side = side.normalize().scale(width / 2);
        Matrix4f m = poseStack.last().pose();
        Vec3[] q = { a.add(side), a.subtract(side), b.subtract(side), b.add(side) };
        // dans les deux sens : le rendu des éclairs cache les faces vues de dos
        for (int i = 0; i < 4; i++) {
            vertex(consumer, m, q[i], r, g, bl, alpha);
        }
        for (int i = 3; i >= 0; i--) {
            vertex(consumer, m, q[i], r, g, bl, alpha);
        }
    }

    private static void vertex(VertexConsumer consumer, Matrix4f m, Vec3 p, float r, float g, float b, float a) {
        consumer.addVertex(m, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, a);
    }
}
