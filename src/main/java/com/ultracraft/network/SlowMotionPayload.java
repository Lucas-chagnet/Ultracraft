package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> serveur : le cavalier de l'Astrévore a cassé sa ligne droite à pleine vitesse (ralenti). */
public record SlowMotionPayload() implements CustomPacketPayload {
    public static final SlowMotionPayload INSTANCE = new SlowMotionPayload();
    public static final Type<SlowMotionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "slow_motion"));
    public static final StreamCodec<ByteBuf, SlowMotionPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
