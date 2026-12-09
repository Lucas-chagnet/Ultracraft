package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> serveur : le joueur commence ou arrête de figer ses roquettes (clic droit maintenu). */
public record FreezeRocketsPayload(boolean freezing) implements CustomPacketPayload {
    public static final Type<FreezeRocketsPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "freeze_rockets"));
    public static final StreamCodec<ByteBuf, FreezeRocketsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, FreezeRocketsPayload::freezing,
            FreezeRocketsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
