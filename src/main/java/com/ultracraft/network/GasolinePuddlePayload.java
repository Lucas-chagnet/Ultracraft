package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Serveur -> clients : une flaque d'essence apparaît, dure plus longtemps ou prend feu (pour dessiner sa tache).
 * @param face  face du bloc où elle est posée (Direction.get3DDataValue)
 * @param ticks temps qu'il lui reste
 */
public record GasolinePuddlePayload(Vec3 pos, int face, int ticks, boolean burning) implements CustomPacketPayload {
    public static final Type<GasolinePuddlePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "gasoline_puddle"));
    private static final StreamCodec<ByteBuf, Vec3> VEC3 = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x,
            ByteBufCodecs.DOUBLE, Vec3::y,
            ByteBufCodecs.DOUBLE, Vec3::z,
            Vec3::new);
    public static final StreamCodec<ByteBuf, GasolinePuddlePayload> STREAM_CODEC = StreamCodec.composite(
            VEC3, GasolinePuddlePayload::pos,
            ByteBufCodecs.VAR_INT, GasolinePuddlePayload::face,
            ByteBufCodecs.VAR_INT, GasolinePuddlePayload::ticks,
            ByteBufCodecs.BOOL, GasolinePuddlePayload::burning,
            GasolinePuddlePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
