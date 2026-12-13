package com.ultracraft.client;

import com.ultracraft.Ultracraft;
import com.ultracraft.weapon.ModParticles;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

/** Goutte d'essence : tombe, et ses images défilent en boucle (6 images par seconde, comme dans le dessin). */
public class GasolineDropParticle extends TextureSheetParticle {
    /** Ticks par image de l'animation (20 ticks / 6 images par seconde). */
    private static final float TICKS_PER_FRAME = 20F / 6F;
    private final SpriteSet sprites;

    protected GasolineDropParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                                   SpriteSet sprites) {
        super(level, x, y, z, vx, vy, vz);
        this.sprites = sprites;
        xd = vx;
        yd = vy;
        zd = vz;
        gravity = 0.9F;
        friction = 0.96F;
        lifetime = 20 + random.nextInt(15);
        quadSize = 0.06F + random.nextFloat() * 0.04F;
        hasPhysics = true;
        setFrame();
    }

    private void setFrame() {
        int frames = 3;
        int frame = (int) (age / TICKS_PER_FRAME) % frames;
        setSprite(sprites.get(frame, frames - 1));
    }

    @Override
    public void tick() {
        super.tick();
        if (onGround) {
            xd *= 0.5;
            zd *= 0.5;
        }
        setFrame();
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_OPAQUE;
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new GasolineDropParticle(level, x, y, z, vx, vy, vz, sprites);
        }
    }

    @EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
    static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        static void onRegisterProviders(RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(ModParticles.GASOLINE_DROP.get(), Provider::new);
        }
    }
}
