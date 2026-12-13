package com.ultracraft.weapon;

import java.util.function.Supplier;

import com.ultracraft.Ultracraft;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Particules du mod (images dans assets/ultracraft/textures/particle). */
public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLE_TYPES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, Ultracraft.MODID);

    /** Goutte d'essence animée (jet du lance-roquette rouge, ennemis imbibés). */
    public static final Supplier<SimpleParticleType> GASOLINE_DROP = PARTICLE_TYPES.register(
            "gasoline_drop", () -> new SimpleParticleType(false));

    private ModParticles() {
    }
}
