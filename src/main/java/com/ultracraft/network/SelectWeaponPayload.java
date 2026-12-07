package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> serveur : le joueur sort une arme (0 = aucune, 1 = revolver) et choisit sa variante. */
public record SelectWeaponPayload(int weapon, int variant) implements CustomPacketPayload {
    public static final Type<SelectWeaponPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "select_weapon"));
    public static final StreamCodec<ByteBuf, SelectWeaponPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SelectWeaponPayload::weapon,
            ByteBufCodecs.VAR_INT, SelectWeaponPayload::variant,
            SelectWeaponPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
