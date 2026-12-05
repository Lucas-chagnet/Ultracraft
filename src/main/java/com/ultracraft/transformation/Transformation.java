package com.ultracraft.transformation;

import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import com.ultracraft.Ultracraft;

/**
 * Définition d'une transformation : son identifiant, son nom affiché, sa couleur
 * dans la roue, et les bonus d'attributs qu'elle donne.
 */
public record Transformation(
        String id,
        int color,
        List<Bonus> bonuses) {

    /** Un bonus d'attribut (ex : +4 dégâts d'attaque). */
    public record Bonus(Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
    }

    /** Nom traduit, clé de langue : transformation.ultracraft.<id> */
    public Component displayName() {
        return Component.translatable("transformation." + Ultracraft.MODID + "." + id);
    }

    /** Identifiant unique du modificateur d'attribut, pour pouvoir le retirer ensuite. */
    public ResourceLocation modifierId(int index) {
        return ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "transformation/" + id + "/" + index);
    }
}
