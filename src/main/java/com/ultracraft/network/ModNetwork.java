package com.ultracraft.network;

import com.ultracraft.Ultracraft;
import com.ultracraft.client.ClientTransformationData;
import com.ultracraft.client.ParryEffects;
import com.ultracraft.client.V1MovementClient;
import com.ultracraft.client.WeaponClient;
import com.ultracraft.combat.V1Punch;
import com.ultracraft.movement.V1MovementServer;
import com.ultracraft.transformation.TransformationManager;
import com.ultracraft.weapon.V1Weapons;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Enregistrement des paquets réseau du mod. */
@EventBusSubscriber(modid = Ultracraft.MODID)
public final class ModNetwork {
    private ModNetwork() {
    }

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToServer(SelectTransformationPayload.TYPE, SelectTransformationPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        TransformationManager.select(player, payload.transformationId());
                    }
                });

        registrar.playToClient(SyncTransformationPayload.TYPE, SyncTransformationPayload.STREAM_CODEC,
                (payload, context) -> ClientTransformationData.set(payload.entityId(), payload.transformationId()));

        // Mouvements de V1
        registrar.playToServer(DashPayload.TYPE, DashPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        V1MovementServer.onDash(player);
                    }
                });
        registrar.playToClient(DashStartPayload.TYPE, DashStartPayload.STREAM_CODEC,
                (payload, context) -> V1MovementClient.onRemoteDash(payload.entityId()));
        registrar.playToClient(StaminaPayload.TYPE, StaminaPayload.STREAM_CODEC,
                (payload, context) -> V1MovementClient.setStamina(payload.stamina()));
        registrar.playToServer(WallJumpPayload.TYPE, WallJumpPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        V1MovementServer.onWallJump(player);
                    }
                });
        registrar.playToClient(WallJumpStartPayload.TYPE, WallJumpStartPayload.STREAM_CODEC,
                (payload, context) -> V1MovementClient.onRemoteWallJump(payload.entityId()));
        registrar.playToServer(SlidePayload.TYPE, SlidePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        V1MovementServer.onSlide(player, payload.sliding());
                    }
                });
        registrar.playToServer(PunchPayload.TYPE, PunchPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        V1Punch.onPunch(player);
                    }
                });
        // Armes de V1
        registrar.playToServer(SelectWeaponPayload.TYPE, SelectWeaponPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        V1Weapons.onSelect(player, payload.weapon(), payload.variant());
                    }
                });
        registrar.playToServer(ShootPayload.TYPE, ShootPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        V1Weapons.onShoot(player);
                    }
                });
        registrar.playToServer(ThrowCoinPayload.TYPE, ThrowCoinPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        V1Weapons.onThrowCoin(player);
                    }
                });
        registrar.playToServer(MountRocketPayload.TYPE, MountRocketPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        com.ultracraft.weapon.Rocket.toggleMount(player);
                    }
                });
        registrar.playToServer(MeteorImpactPayload.TYPE, MeteorImpactPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player
                            && player.getVehicle() instanceof com.ultracraft.boss.Astrevore dragon) {
                        dragon.meteorImpact(player, new net.minecraft.world.phys.Vec3(payload.x(), payload.y(), payload.z()),
                                payload.speed(), payload.size());
                    }
                });
        registrar.playToServer(DragonShootPayload.TYPE, DragonShootPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player
                            && player.getVehicle() instanceof com.ultracraft.boss.Astrevore dragon) {
                        dragon.riderShoot(player);
                    }
                });
        registrar.playToServer(DragonDodgePayload.TYPE, DragonDodgePayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player
                            && player.getVehicle() instanceof com.ultracraft.boss.Astrevore dragon
                            && dragon.getControllingPassenger() == player) {
                        dragon.syncDodge(payload.right());
                    }
                });
        registrar.playToServer(CannonballPayload.TYPE, CannonballPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        V1Weapons.onCannonball(player, payload.charge());
                    }
                });
        registrar.playToServer(FreezeRocketsPayload.TYPE, FreezeRocketsPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        V1Weapons.onFreezeRockets(player, payload.freezing());
                    }
                });
        registrar.playToServer(SpinShotPayload.TYPE, SpinShotPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        V1Weapons.onSpinShot(player, payload.charge());
                    }
                });
        registrar.playToServer(ChargedShotPayload.TYPE, ChargedShotPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) {
                        V1Weapons.onChargedShot(player);
                    }
                });
        registrar.playToClient(WeaponStatePayload.TYPE, WeaponStatePayload.STREAM_CODEC,
                (payload, context) -> WeaponClient.onRemoteWeapon(payload.entityId(), payload.weapon(), payload.variant()));
        registrar.playToClient(LaserBeamPayload.TYPE, LaserBeamPayload.STREAM_CODEC,
                (payload, context) -> WeaponClient.onLaser(payload.from(), payload.to()));
        registrar.playToClient(GasolinePuddlePayload.TYPE, GasolinePuddlePayload.STREAM_CODEC,
                (payload, context) -> com.ultracraft.client.GasolineClient.onPuddle(payload.pos(), payload.face(),
                        payload.ticks(), payload.burning()));
        registrar.playToClient(SoakPayload.TYPE, SoakPayload.STREAM_CODEC,
                (payload, context) -> com.ultracraft.client.SoakClient.onSoak(payload.entityId(), payload.amount()));
        registrar.playToClient(ParryPayload.TYPE, ParryPayload.STREAM_CODEC,
                (payload, context) -> ParryEffects.onParry(payload.entityId()));
        registrar.playToClient(SlideStatePayload.TYPE, SlideStatePayload.STREAM_CODEC,
                (payload, context) -> V1MovementClient.onRemoteSlide(payload.entityId(), payload.sliding()));
        // Griffes d'Astrévore : animation des trois coups chez tous les joueurs qui voient celui qui frappe
        registrar.playToClient(ClawComboPayload.TYPE, ClawComboPayload.STREAM_CODEC,
                (payload, context) -> com.ultracraft.client.AstrevoreClawsClient.onCombo(payload.entityId(), payload.start()));
    }
}
