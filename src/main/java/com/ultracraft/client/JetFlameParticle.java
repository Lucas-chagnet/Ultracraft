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
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

/**
 * Flamme de réacteur (image dessinée dans Pixelorama) : lumineuse même la nuit, elle jaillit vite vers
 * l'arrière, gonfle un peu puis s'assombrit en fumée et s'efface. Collées les unes aux autres, elles
 * forment le jet des ailes de l'Astrévore.
 */
public class JetFlameParticle extends TextureSheetParticle {
    private final float startSize;

    protected JetFlameParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                               SpriteSet sprites) {
        super(level, x, y, z, vx, vy, vz);
        xd = vx;
        yd = vy;
        zd = vz;
        gravity = 0F;
        friction = 0.86F;
        hasPhysics = false;
        lifetime = 7 + random.nextInt(6);
        startSize = 0.35F + random.nextFloat() * 0.25F;
        quadSize = startSize;
        roll = random.nextFloat() * Mth.TWO_PI;
        oRoll = roll;
        pickSprite(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        float life = age / (float) lifetime;
        quadSize = startSize * (1F + life * 1.2F); // le jet s'évase
        float bright = life < 0.5F ? 1F : Mth.lerp((life - 0.5F) * 2F, 1F, 0.25F); // puis vire à la fumée
        setColor(bright, bright, bright);
        alpha = life < 0.6F ? 1F : 1F - (life - 0.6F) / 0.4F;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0; // toujours pleine lumière : ça brille la nuit
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new JetFlameParticle(level, x, y, z, vx, vy, vz, sprites);
        }
    }

    @EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
    static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        static void onRegisterProviders(RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(ModParticles.JET_FLAME.get(), Provider::new);
        }
    }
}
