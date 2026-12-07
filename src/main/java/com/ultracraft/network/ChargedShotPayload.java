package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> serveur : le joueur lâche un tir chargé (laser) du revolver. */
public record ChargedShotPayload() implements CustomPacketPayload {
    public static final ChargedShotPayload INSTANCE = new ChargedShotPayload();
    public static final Type<ChargedShotPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "charged_shot"));
    public static final StreamCodec<ByteBuf, ChargedShotPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
