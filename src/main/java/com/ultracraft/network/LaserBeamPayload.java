package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Serveur -> clients : un laser du revolver a été tiré entre deux points (pour l'afficher). */
public record LaserBeamPayload(Vec3 from, Vec3 to) implements CustomPacketPayload {
    public static final Type<LaserBeamPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "laser_beam"));
    private static final StreamCodec<ByteBuf, Vec3> VEC3 = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x,
            ByteBufCodecs.DOUBLE, Vec3::y,
            ByteBufCodecs.DOUBLE, Vec3::z,
            Vec3::new);
    public static final StreamCodec<ByteBuf, LaserBeamPayload> STREAM_CODEC = StreamCodec.composite(
            VEC3, LaserBeamPayload::from,
            VEC3, LaserBeamPayload::to,
            LaserBeamPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
