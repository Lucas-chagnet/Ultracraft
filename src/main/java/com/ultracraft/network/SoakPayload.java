package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Serveur -> clients : quantité d'essence sur un ennemi (0 = propre, 1 = trempé), pour le noircir. */
public record SoakPayload(int entityId, float amount) implements CustomPacketPayload {
    public static final Type<SoakPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "soak"));
    public static final StreamCodec<ByteBuf, SoakPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SoakPayload::entityId,
            ByteBufCodecs.FLOAT, SoakPayload::amount,
            SoakPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
