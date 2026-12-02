package com.monmod.network;

import com.monmod.MonMod;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client -> serveur : le joueur a choisi une transformation dans la roue ("" = se détransformer). */
public record SelectTransformationPayload(String transformationId) implements CustomPacketPayload {
    public static final Type<SelectTransformationPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MonMod.MODID, "select_transformation"));

    public static final StreamCodec<ByteBuf, SelectTransformationPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), SelectTransformationPayload::transformationId,
            SelectTransformationPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
