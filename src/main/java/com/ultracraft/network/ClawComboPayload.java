package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Serveur -> clients : un joueur commence (ou arrête) ses trois coups de griffe d'Astrévore. */
public record ClawComboPayload(int entityId, boolean start) implements CustomPacketPayload {
    public static final Type<ClawComboPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "claw_combo"));
    public static final StreamCodec<ByteBuf, ClawComboPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ClawComboPayload::entityId,
            ByteBufCodecs.BOOL, ClawComboPayload::start,
            ClawComboPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
