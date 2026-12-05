package com.ultracraft.network;

import com.ultracraft.Ultracraft;
import com.ultracraft.client.ClientTransformationData;
import com.ultracraft.transformation.TransformationManager;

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
    }
}
