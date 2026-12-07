package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> serveur : le joueur lance une pièce (variante Marksman). */
public record ThrowCoinPayload() implements CustomPacketPayload {
    public static final ThrowCoinPayload INSTANCE = new ThrowCoinPayload();
    public static final Type<ThrowCoinPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "throw_coin"));
    public static final StreamCodec<ByteBuf, ThrowCoinPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
