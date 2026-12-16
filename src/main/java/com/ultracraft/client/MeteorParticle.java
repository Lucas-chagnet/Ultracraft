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
 * Particules de la météorite de l'Astrévore (images blanches générées, colorées ici) :
 * <ul>
 * <li>PLASMA : boule de plasma qui bouillonne, passe du blanc au jaune, à l'orange puis au rouge sombre ;</li>
 * <li>EMBER : braise qui jaillit, retombe et clignote en refroidissant ;</li>
 * <li>RING : onde de choc, anneau qui s'élargit très vite devant le museau et s'efface.</li>
 * </ul>
 * Toutes brillent même la nuit.
 */
public class MeteorParticle extends TextureSheetParticle {
    public enum Kind { PLASMA, EMBER, RING }

    /** Couleurs de refroidissement : blanc chaud -> jaune -> orange -> rouge sombre. */
    private static final float[][] HEAT = {
            { 1F, 1F, 0.95F }, { 1F, 0.9F, 0.45F }, { 1F, 0.55F, 0.12F }, { 0.85F, 0.18F, 0.05F }, { 0.25F, 0.06F, 0.04F } };

    private final Kind kind;
    private final SpriteSet sprites;
    private final float startSize;

    protected MeteorParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                             SpriteSet sprites, Kind kind) {
        super(level, x, y, z, vx, vy, vz);
        this.kind = kind;
        this.sprites = sprites;
        xd = vx;
        yd = vy;
        zd = vz;
        hasPhysics = false;
        roll = random.nextFloat() * Mth.TWO_PI;
        oRoll = roll;
        switch (kind) {
            case PLASMA -> {
                gravity = 0F;
                friction = 0.88F;
                lifetime = 8 + random.nextInt(6);
                startSize = 0.22F + random.nextFloat() * 0.22F;
            }
            case EMBER -> {
                gravity = 0.6F;
                friction = 0.94F;
                hasPhysics = true;
                lifetime = 20 + random.nextInt(20);
                startSize = 0.04F + random.nextFloat() * 0.04F;
            }
            default -> {
                gravity = 0F;
                friction = 0.7F;
                lifetime = 6;
                startSize = 0.3F;
            }
        }
        quadSize = startSize;
        updateLook();
    }

    private void updateLook() {
        float life = Mth.clamp(age / (float) lifetime, 0F, 1F);
        switch (kind) {
            case PLASMA -> {
                setSpriteFromAge(sprites); // bouillonne
                quadSize = startSize * (1F + life * 0.8F);
                heat(life);
                alpha = life < 0.55F ? 1F : 1F - (life - 0.55F) / 0.45F;
            }
            case EMBER -> {
                setSprite(sprites.get(0, 1));
                heat(0.2F + life * 0.7F);
                alpha = random.nextFloat() < 0.15F ? 0.4F : 1F; // clignote
            }
            default -> {
                setSprite(sprites.get(0, 1));
                quadSize = startSize + life * 2F; // s'élargit très vite
                setColor(1F, 0.85F, 0.6F);
                alpha = 1F - life;
            }
        }
    }

    /** Couleur selon la température (0 = blanc chaud, 1 = presque éteint). */
    private void heat(float t) {
        float f = Mth.clamp(t, 0F, 1F) * (HEAT.length - 1);
        int i = Math.min(HEAT.length - 2, (int) f);
        float k = f - i;
        setColor(Mth.lerp(k, HEAT[i][0], HEAT[i + 1][0]), Mth.lerp(k, HEAT[i][1], HEAT[i + 1][1]),
                Mth.lerp(k, HEAT[i][2], HEAT[i + 1][2]));
    }

    @Override
    public void tick() {
        super.tick();
        updateLook();
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public record Provider(SpriteSet sprites, Kind kind) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new MeteorParticle(level, x, y, z, vx, vy, vz, sprites, kind);
        }
    }

    @EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
    static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        static void onRegisterProviders(RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(ModParticles.METEOR_PLASMA.get(), s -> new Provider(s, Kind.PLASMA));
            event.registerSpriteSet(ModParticles.METEOR_EMBER.get(), s -> new Provider(s, Kind.EMBER));
            event.registerSpriteSet(ModParticles.METEOR_RING.get(), s -> new Provider(s, Kind.RING));
        }
    }
}
