package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> serveur : touche pour monter sur la roquette la plus proche (ou en descendre). */
public record MountRocketPayload() implements CustomPacketPayload {
    public static final MountRocketPayload INSTANCE = new MountRocketPayload();
    public static final Type<MountRocketPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "mount_rocket"));
    public static final StreamCodec<ByteBuf, MountRocketPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
