package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client -> serveur : le cavalier de l'Astrévore vient d'esquiver (vers la droite ou la gauche). Le
 * serveur l'annonce aux autres joueurs, qui voient alors le dragon faire son tonneau.
 */
public record DragonDodgePayload(boolean right) implements CustomPacketPayload {
    public static final Type<DragonDodgePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "dragon_dodge"));
    public static final StreamCodec<ByteBuf, DragonDodgePayload> STREAM_CODEC =
            ByteBufCodecs.BOOL.map(DragonDodgePayload::new, DragonDodgePayload::right);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
