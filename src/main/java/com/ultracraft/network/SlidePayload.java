package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> serveur : le joueur commence ou arrête de glisser. */
public record SlidePayload(boolean sliding) implements CustomPacketPayload {
    public static final Type<SlidePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "slide"));
    public static final StreamCodec<ByteBuf, SlidePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, SlidePayload::sliding,
            SlidePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
