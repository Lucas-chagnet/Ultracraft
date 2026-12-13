package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> serveur : clic droit relâché avec le lance-roquette vert, boulet chargé pendant {@code charge} ticks. */
public record CannonballPayload(int charge) implements CustomPacketPayload {
    public static final Type<CannonballPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "cannonball"));
    public static final StreamCodec<ByteBuf, CannonballPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CannonballPayload::charge,
            CannonballPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
