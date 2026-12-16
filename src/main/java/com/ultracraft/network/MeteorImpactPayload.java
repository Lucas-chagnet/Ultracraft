package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> serveur : l'Astrévore en météorite vient de percuter un bloc à cette position. */
public record MeteorImpactPayload(double x, double y, double z, float speed, float size) implements CustomPacketPayload {
    public static final Type<MeteorImpactPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "meteor_impact"));
    public static final StreamCodec<ByteBuf, MeteorImpactPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, MeteorImpactPayload::x,
            ByteBufCodecs.DOUBLE, MeteorImpactPayload::y,
            ByteBufCodecs.DOUBLE, MeteorImpactPayload::z,
            ByteBufCodecs.FLOAT, MeteorImpactPayload::speed,
            ByteBufCodecs.FLOAT, MeteorImpactPayload::size,
            MeteorImpactPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
