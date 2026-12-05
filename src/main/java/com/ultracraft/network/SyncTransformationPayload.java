package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Serveur -> client : transformation active d'un joueur ("" = aucune). */
public record SyncTransformationPayload(int entityId, String transformationId) implements CustomPacketPayload {
    public static final Type<SyncTransformationPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "sync_transformation"));

    public static final StreamCodec<ByteBuf, SyncTransformationPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SyncTransformationPayload::entityId,
            ByteBufCodecs.stringUtf8(64), SyncTransformationPayload::transformationId,
            SyncTransformationPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
