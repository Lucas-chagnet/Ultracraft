package com.ultracraft.network;

import com.ultracraft.Ultracraft;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> serveur : le cavalier de l'Astrévore lui fait tirer un orbe d'énergie. */
public record DragonShootPayload() implements CustomPacketPayload {
    public static final DragonShootPayload INSTANCE = new DragonShootPayload();
    public static final Type<DragonShootPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "dragon_shoot"));
    public static final StreamCodec<ByteBuf, DragonShootPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
