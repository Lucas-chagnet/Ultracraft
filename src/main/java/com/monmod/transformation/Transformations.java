package com.monmod.transformation;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Liste de toutes les transformations du mod.
 * Pour en ajouter une : copier le bloc de V1, changer l'id, la couleur et les bonus,
 * puis ajouter son nom dans les fichiers de langue (transformation.monmod.<id>).
 * L'ordre d'ajout = l'ordre dans la roue.
 */
public final class Transformations {
    private static final Map<String, Transformation> ALL = new LinkedHashMap<>();

    public static final Transformation V1 = register(new Transformation(
            "v1",
            0xFFE0B020, // couleur ARGB dans la roue (doré)
            List.of(
                    new Transformation.Bonus(Attributes.ATTACK_DAMAGE, 4.0, Operation.ADD_VALUE),
                    new Transformation.Bonus(Attributes.MOVEMENT_SPEED, 0.20, Operation.ADD_MULTIPLIED_BASE),
                    new Transformation.Bonus(Attributes.ARMOR, 4.0, Operation.ADD_VALUE)),
            ParticleTypes.FLAME));

    private Transformations() {
    }

    private static Transformation register(Transformation transformation) {
        ALL.put(transformation.id(), transformation);
        return transformation;
    }

    /** Retourne la transformation, ou null si l'id est inconnu (ou vide = aucune). */
    public static Transformation get(String id) {
        return ALL.get(id);
    }

    public static Collection<Transformation> all() {
        return Collections.unmodifiableCollection(ALL.values());
    }
}
