package com.ultracraft.client;

import com.ultracraft.Ultracraft;
import com.ultracraft.boss.Astrevore;
import com.ultracraft.network.DragonShootPayload;

import org.joml.Quaternionf;

import com.mojang.math.Axis;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Commandes de l'Astrévore quand on le chevauche : le vol est calculé côté client (comme pour un cheval),
 * on lui passe donc directement les touches. Seul le tir passe par le serveur.
 */
@EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
public final class AstrevoreClient {
    private AstrevoreClient() {
    }

    /** Inclinaison appliquée au cavalier en cours de rendu (à défaire après). */
    private static Quaternionf riderTilt;

    /**
     * Le cavalier s'incline avec le dragon (montée, piqué) : il reste assis perpendiculaire à son dos.
     * Priorité haute pour passer avant le rendu de V1, qui annule l'événement et dessine lui-même.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void tiltRider(RenderPlayerEvent.Pre event) {
        riderTilt = null;
        if (!(event.getEntity().getVehicle() instanceof Astrevore dragon)) {
            return;
        }
        float pt = event.getPartialTick();
        float pitch = dragon.getViewXRot(pt);
        if (Math.abs(pitch) < 0.01F && Math.abs(dragon.getViewRoll(pt)) < 0.01F) {
            return;
        }
        float yaw = Mth.rotLerp(pt, dragon.yBodyRotO, dragon.yBodyRot);
        // rotation autour de l'axe "droite" du dragon, centrée sur le bas du cavalier (là où il est assis)
        riderTilt = Axis.YP.rotationDegrees(-yaw).mul(Axis.XP.rotationDegrees(pitch))
                .mul(Axis.ZP.rotationDegrees(dragon.getViewRoll(pt))).mul(Axis.YP.rotationDegrees(yaw));
        event.getPoseStack().mulPose(riderTilt);
    }

    /** Rendu annulé (V1 dessiné à la place) : on défait l'inclinaison tout de suite. */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    static void untiltIfCanceled(RenderPlayerEvent.Pre event) {
        if (event.isCanceled() && riderTilt != null) {
            event.getPoseStack().mulPose(new Quaternionf(riderTilt).conjugate());
            riderTilt = null;
        }
    }

    @SubscribeEvent
    static void untilt(RenderPlayerEvent.Post event) {
        if (riderTilt != null) {
            event.getPoseStack().mulPose(new Quaternionf(riderTilt).conjugate());
            riderTilt = null;
        }
    }

    /** Caméra éloignée quand on chevauche le dragon, pour bien le voir en entier. */
    private static final float RIDE_CAMERA_DISTANCE = 10F;
    /** Sensation de vitesse : champ de vision élargi selon la vitesse et l'accélération (degrés max). */
    private static final float MAX_FOV_BOOST = 40F;
    /** En accélérant, la caméra est "tirée" en arrière (blocs max) puis revient. */
    private static final float MAX_CAMERA_PULL = 7F;
    private static float fovBoost;
    private static float fovBoostO;
    private static float cameraPull;
    private static float cameraPullO;
    /** Tremblement de la caméra (1 au grand coup d'accélération, puis s'atténue). */
    private static float shake;
    private static double lastSpeed;
    private static final java.util.Random SHAKE_RANDOM = new java.util.Random();
    /** La caméra est montée de ça (blocs) au-dessus du dragon, pour que son dos ne cache pas la vue. */
    private static final double CAMERA_RAISE = 4.0;
    private static java.lang.reflect.Method setCameraPosition;

    /** Déplace la caméra (méthode protégée de Minecraft, appelée par réflexion une fois trouvée). */
    private static void moveCamera(net.minecraft.client.Camera camera, net.minecraft.world.phys.Vec3 pos) {
        try {
            if (setCameraPosition == null) {
                setCameraPosition = net.minecraft.client.Camera.class.getDeclaredMethod("setPosition",
                        net.minecraft.world.phys.Vec3.class);
                setCameraPosition.setAccessible(true);
            }
            setCameraPosition.invoke(camera, pos);
        } catch (ReflectiveOperationException e) {
            setCameraPosition = null;
        }
    }

    /** La caméra penche avec le dragon dans les virages (moitié de son inclinaison). */
    private static final float CAMERA_ROLL = 0.5F;
    /** Vue d'avant la chevauchée, remise en descendant (null = pas sur le dragon). */
    private static CameraType cameraBeforeRide;

    @SubscribeEvent
    static void onCameraDistance(CalculateDetachedCameraDistanceEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getVehicle() instanceof Astrevore) {
            float pt = event.getCamera().getPartialTickTime();
            event.setDistance(Math.max(event.getDistance(), RIDE_CAMERA_DISTANCE + Mth.lerp(pt, cameraPullO, cameraPull)));
        }
    }

    @SubscribeEvent
    static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getVehicle() instanceof Astrevore dragon) {
            event.setRoll(event.getRoll() + dragon.getBankRoll((float) event.getPartialTick()) * CAMERA_ROLL);
            if (!mc.options.getCameraType().isFirstPerson()) {
                moveCamera(event.getCamera(), event.getCamera().getPosition().add(0, CAMERA_RAISE, 0));
            }
            if (shake > 0.01F) {
                event.setYaw(event.getYaw() + (SHAKE_RANDOM.nextFloat() - 0.5F) * shake * 4F);
                event.setPitch(event.getPitch() + (SHAKE_RANDOM.nextFloat() - 0.5F) * shake * 4F);
            }
        }
    }

    @SubscribeEvent
    static void onFov(ViewportEvent.ComputeFov event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getVehicle() instanceof Astrevore) {
            event.setFOV(event.getFOV() + Mth.lerp((float) event.getPartialTick(), fovBoostO, fovBoost));
        }
    }

    /** Vitesse et accélération du dragon -> champ de vision, recul de la caméra et tremblement. */
    private static void updateSpeedFeel(Astrevore dragon) {
        fovBoostO = fovBoost;
        cameraPullO = cameraPull;
        double speed = dragon == null ? 0 : dragon.getDeltaMovement().length();
        double accel = dragon == null ? 0 : speed - lastSpeed;
        lastSpeed = speed;
        float wantedFov = (float) Math.min(MAX_FOV_BOOST, speed * 6 + Math.max(0, accel) * 60);
        fovBoost += (wantedFov - fovBoost) * (wantedFov > fovBoost ? 0.35F : 0.1F);
        float wantedPull = (float) Math.min(MAX_CAMERA_PULL, Math.max(0, accel) * 25 + speed * 0.6);
        cameraPull += (wantedPull - cameraPull) * (wantedPull > cameraPull ? 0.4F : 0.08F);
        if (accel > 0.25) {
            shake = Math.min(1F, shake + (float) accel * 2F); // grand coup d'accélération
        }
        shake *= 0.85F;
        if (dragon != null && dragon.isMeteor()) {
            shake = Math.max(shake, 0.35F); // la météorite fait trembler la vue
        }
        if (speed > 2.5) {
            shake = Math.max(shake, (float) Math.min(0.25, (speed - 2.5) * 0.08)); // vibre à très grande vitesse
        }
    }

    // ---- on le quitte en vol : on garde son élan et, avec des élytres (ou les ailes d'Astrévore), on plane
    private static Astrevore lastDragon;
    private static net.minecraft.world.phys.Vec3 lastDragonVelocity = net.minecraft.world.phys.Vec3.ZERO;
    private static boolean lastDragonAirborne;

    private static void leaveInFlight(Minecraft mc) {
        net.minecraft.client.player.LocalPlayer me = mc.player;
        if (me != null && me.getVehicle() instanceof Astrevore dragon) {
            lastDragon = dragon;
            lastDragonVelocity = dragon.getDeltaMovement();
            lastDragonAirborne = !dragon.onGround();
            return;
        }
        if (lastDragon == null) {
            return;
        }
        lastDragon = null;
        if (me == null || !lastDragonAirborne || me.onGround() || me.isPassenger()) {
            return;
        }
        me.setDeltaMovement(lastDragonVelocity);
        if (me.tryToStartFallFlying()) {
            me.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(me,
                    net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
        }
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        leaveInFlight(mc);
        boolean riding = mc.player != null && mc.player.getVehicle() instanceof Astrevore;
        // en montant : vue de derrière (caméra éloignée) ; en descendant : on remet la vue d'avant
        if (riding && cameraBeforeRide == null) {
            cameraBeforeRide = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        } else if (!riding && cameraBeforeRide != null) {
            mc.options.setCameraType(cameraBeforeRide);
            cameraBeforeRide = null;
        }
        updateSpeedFeel(riding ? (Astrevore) mc.player.getVehicle() : null);
        if (mc.player == null || !(mc.player.getVehicle() instanceof Astrevore dragon)) {
            while (ModKeyMappings.DRAGON_SHOOT.consumeClick()) {
                // touche ignorée hors du dragon
            }
            return;
        }
        boolean free = mc.screen == null;
        dragon.riderUp = free && mc.options.keyJump.isDown();
        dragon.riderBoost = free && mc.options.keySprint.isDown();
        while (ModKeyMappings.DRAGON_SHOOT.consumeClick()) {
            PacketDistributor.sendToServer(DragonShootPayload.INSTANCE);
        }
        doubleTaps(mc, dragon, free);
        if (windSound == null || windSound.isStopped()) {
            windSound = new DragonWindSound(mc.player);
            mc.getSoundManager().play(windSound);
        }
        windLines(mc, dragon);
    }

    // ---- doubles appuis en vol : avancer = croisière, gauche / droite = esquive
    private static final int DOUBLE_TAP_TICKS = 7;
    private static int clientTicks;
    private static int lastUpTap = -100;
    private static int lastLeftTap = -100;
    private static int lastRightTap = -100;
    private static boolean upWasDown;
    private static boolean leftWasDown;
    private static boolean rightWasDown;
    private static DragonWindSound windSound;

    private static void doubleTaps(Minecraft mc, Astrevore dragon, boolean free) {
        clientTicks++;
        boolean up = free && mc.options.keyUp.isDown();
        boolean left = free && mc.options.keyLeft.isDown();
        boolean right = free && mc.options.keyRight.isDown();
        boolean airborne = !dragon.onGround();
        if (up && !upWasDown) {
            if (airborne && clientTicks - lastUpTap <= DOUBLE_TAP_TICKS) {
                dragon.riderCruise = !dragon.riderCruise;
                mc.player.displayClientMessage(Component.translatable(dragon.riderCruise
                        ? "message.ultracraft.dragon_cruise_on" : "message.ultracraft.dragon_cruise_off"), true);
                lastUpTap = -100;
            } else {
                lastUpTap = clientTicks;
            }
        }
        if (dragon.riderCruise && free && mc.options.keyDown.isDown()) {
            dragon.riderCruise = false; // freiner arrête la croisière
            mc.player.displayClientMessage(Component.translatable("message.ultracraft.dragon_cruise_off"), true);
        }
        if (left && !leftWasDown) {
            if (airborne && clientTicks - lastLeftTap <= DOUBLE_TAP_TICKS) {
                dragon.riderDodge = -1;
                lastLeftTap = -100;
            } else {
                lastLeftTap = clientTicks;
            }
        }
        if (right && !rightWasDown) {
            if (airborne && clientTicks - lastRightTap <= DOUBLE_TAP_TICKS) {
                dragon.riderDodge = 1;
                lastRightTap = -100;
            } else {
                lastRightTap = clientTicks;
            }
        }
        upWasDown = up;
        leftWasDown = left;
        rightWasDown = right;
    }

    /** Vitesse (blocs par tick) à partir de laquelle des traînées de vent filent autour du cavalier. */
    private static final double WIND_LINES_SPEED = 1.4;

    /** Traînées de vent : posées devant, tout autour de l'axe du vol, le dragon les traverse. */
    private static void windLines(Minecraft mc, Astrevore dragon) {
        net.minecraft.world.phys.Vec3 v = dragon.getDeltaMovement();
        double speed = v.length();
        if (speed < WIND_LINES_SPEED || dragon.onGround() || mc.level == null) {
            return;
        }
        net.minecraft.world.phys.Vec3 dir = v.scale(1 / speed);
        net.minecraft.world.phys.Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        net.minecraft.world.phys.Vec3 a = dir.cross(Math.abs(dir.y) > 0.9
                ? new net.minecraft.world.phys.Vec3(1, 0, 0) : new net.minecraft.world.phys.Vec3(0, 1, 0)).normalize();
        net.minecraft.world.phys.Vec3 b = dir.cross(a);
        net.minecraft.util.RandomSource random = mc.level.getRandom();
        int count = (int) Math.min(6, (speed - WIND_LINES_SPEED) * 2.5 + random.nextDouble());
        for (int i = 0; i < count; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double radius = 2.5 + random.nextDouble() * 5;
            double ahead = 6 + random.nextDouble() * 14;
            net.minecraft.world.phys.Vec3 p = cam.add(dir.scale(ahead))
                    .add(a.scale(Math.cos(angle) * radius)).add(b.scale(Math.sin(angle) * radius));
            mc.level.addParticle(com.ultracraft.weapon.ModParticles.WIND_LINE.get(), true, p.x, p.y, p.z, v.x, v.y, v.z);
        }
    }
}
