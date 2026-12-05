package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Serveur -> clients : un joueur vient de renvoyer un projectile (animation, flash, tremblement). */
public record ParryPayload(int entityId) implements CustomPacketPayload {
    public static final Type<ParryPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "parry"));
    public static final StreamCodec<ByteBuf, ParryPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ParryPayload::entityId,
            ParryPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
