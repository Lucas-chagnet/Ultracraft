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

    /** Flamme des réacteurs de l'Astrévore (jet des ailes). */
    public static final Supplier<SimpleParticleType> JET_FLAME = PARTICLE_TYPES.register(
            "jet_flame", () -> new SimpleParticleType(false));

    /** Météorite de l'Astrévore : boule de plasma, braise, onde de choc. */
    public static final Supplier<SimpleParticleType> METEOR_PLASMA = PARTICLE_TYPES.register(
            "meteor_plasma", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> METEOR_EMBER = PARTICLE_TYPES.register(
            "meteor_ember", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> METEOR_RING = PARTICLE_TYPES.register(
            "meteor_ring", () -> new SimpleParticleType(false));

    private ModParticles() {
    }
}
