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
    /** La même flamme en petit, derrière les pointes jaunes des griffes d'Astrévore. */
    public static final Supplier<SimpleParticleType> CLAW_FLAME = PARTICLE_TYPES.register(
            "claw_flame", () -> new SimpleParticleType(false));
    /** Traînée de vent autour du cavalier de l'Astrévore quand il va vite (sensation de vitesse). */
    public static final Supplier<SimpleParticleType> WIND_LINE = PARTICLE_TYPES.register(
            "wind_line", () -> new SimpleParticleType(true));

    /** Météorite de l'Astrévore : boule de plasma, braise, onde de choc. */
    public static final Supplier<SimpleParticleType> METEOR_PLASMA = PARTICLE_TYPES.register(
            "meteor_plasma", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> METEOR_EMBER = PARTICLE_TYPES.register(
            "meteor_ember", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> METEOR_RING = PARTICLE_TYPES.register(
            "meteor_ring", () -> new SimpleParticleType(false));

    /** Attaques au sol de l'Astrévore : griffure, onde de choc au sol, poussière, éclats de roche. */
    public static final Supplier<SimpleParticleType> CLAW_SLASH = PARTICLE_TYPES.register(
            "claw_slash", () -> new SimpleParticleType(true));
    public static final Supplier<SimpleParticleType> STOMP_WAVE = PARTICLE_TYPES.register(
            "stomp_wave", () -> new SimpleParticleType(true));
    public static final Supplier<SimpleParticleType> STOMP_DUST = PARTICLE_TYPES.register(
            "stomp_dust", () -> new SimpleParticleType(false));
    public static final Supplier<SimpleParticleType> STOMP_DEBRIS = PARTICLE_TYPES.register(
            "stomp_debris", () -> new SimpleParticleType(false));

    private ModParticles() {
    }
}
