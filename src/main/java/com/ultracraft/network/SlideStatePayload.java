package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Serveur -> clients : un joueur commence ou arrête de glisser (pour son animation). */
public record SlideStatePayload(int entityId, boolean sliding) implements CustomPacketPayload {
    public static final Type<SlideStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "slide_state"));
    public static final StreamCodec<ByteBuf, SlideStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SlideStatePayload::entityId,
            ByteBufCodecs.BOOL, SlideStatePayload::sliding,
            SlideStatePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
