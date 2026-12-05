package com.ultracraft.transformation;

import java.util.function.Supplier;

import com.mojang.serialization.Codec;
import com.ultracraft.Ultracraft;

import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Données stockées sur le joueur (sauvegardées avec la partie). */
public final class ModAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Ultracraft.MODID);

    /** Id de la transformation active ("" = aucune). Non conservée à la mort. */
    public static final Supplier<AttachmentType<String>> ACTIVE_TRANSFORMATION = ATTACHMENT_TYPES.register(
            "active_transformation",
            () -> AttachmentType.builder(() -> "").serialize(Codec.STRING).build());

    private ModAttachments() {
    }
}
