package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Serveur -> clients : arme sortie par un joueur et sa variante (pour l'afficher). */
public record WeaponStatePayload(int entityId, int weapon, int variant) implements CustomPacketPayload {
    public static final Type<WeaponStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "weapon_state"));
    public static final StreamCodec<ByteBuf, WeaponStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WeaponStatePayload::entityId,
            ByteBufCodecs.VAR_INT, WeaponStatePayload::weapon,
            ByteBufCodecs.VAR_INT, WeaponStatePayload::variant,
            WeaponStatePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
