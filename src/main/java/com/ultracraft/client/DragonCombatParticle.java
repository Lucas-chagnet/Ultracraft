package com.ultracraft.client;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ultracraft.Ultracraft;
import com.ultracraft.weapon.ModParticles;

import net.minecraft.client.Camera;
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
 * Particules des attaques au sol de l'Astrévore (images blanches générées, colorées ici) :
 * <ul>
 * <li>SLASH : griffure, 3 coups presque parallèles brûlants, dressés face à la cible, qui se tracent puis s'effacent
 * (vitesse = direction avant x/z, y = +1 patte gauche / -1 patte droite, |y| &lt; 1 pour une griffure plus petite) ;</li>
 * <li>WAVE : onde de choc à plat sur le sol, qui s'élargit jusqu'au rayon donné (vitesse x) ;</li>
 * <li>DUST : nuage de poussière soulevé, qui gonfle et retombe doucement ;</li>
 * <li>DEBRIS : éclats de roche projetés, qui tournent, retombent et rebondissent.</li>
 * </ul>
 */
public class DragonCombatParticle extends TextureSheetParticle {
    public enum Kind { SLASH, WAVE, DUST, DEBRIS }

    private final Kind kind;
    private final SpriteSet sprites;
    private final float startSize;
    private float spin;
    private Quaternionf facing;
    private float waveRadius;
    /** Griffure de la patte droite : texture retournée de gauche à droite (vrai miroir, pas une rotation). */
    private boolean mirrored;

    protected DragonCombatParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                                   SpriteSet sprites, Kind kind) {
        super(level, x, y, z, 0, 0, 0);
        this.kind = kind;
        this.sprites = sprites;
        hasPhysics = false;
        switch (kind) {
            case SLASH -> {
                lifetime = 12;
                // |y| = taille (1 = griffure de l'Astrévore, plus petit pour les griffes du joueur)
                startSize = 3.2F * Mth.clamp((float) Math.abs(vy), 0.1F, 1F);
                facing = slashFacing(vx, vz);
                mirrored = vy < 0;
                xd = yd = zd = 0;
                setColor(1F, 0.55F, 0.2F);
            }
            case WAVE -> {
                lifetime = 12;
                startSize = 0.5F;
                waveRadius = (float) Math.max(1, vx);
                facing = new Quaternionf().rotationX(-Mth.HALF_PI); // couché à plat, face vers le haut
                xd = yd = zd = 0;
                setColor(0.85F, 0.74F, 0.58F);
            }
            case DUST -> {
                lifetime = 22 + random.nextInt(16);
                startSize = 0.7F + random.nextFloat() * 0.6F;
                xd = vx;
                yd = vy;
                zd = vz;
                friction = 0.86F;
                gravity = -0.01F; // monte un peu
                float g = 0.5F + random.nextFloat() * 0.12F;
                setColor(g * 1.15F, g, g * 0.82F);
            }
            default -> {
                lifetime = 30 + random.nextInt(25);
                startSize = 0.1F + random.nextFloat() * 0.1F;
                xd = vx;
                yd = vy;
                zd = vz;
                gravity = 1.1F;
                friction = 0.96F;
                hasPhysics = true;
                spin = (random.nextFloat() - 0.5F) * 0.6F;
                float g = 0.42F + random.nextFloat() * 0.1F;
                setColor(g, g * 0.95F, g * 0.9F);
            }
        }
        roll = kind == Kind.DUST || kind == Kind.DEBRIS ? random.nextFloat() * Mth.TWO_PI : 0F;
        oRoll = roll;
        quadSize = startSize;
        if (kind == Kind.DEBRIS) {
            setSprite(sprites.get(random));
        } else {
            setSpriteFromAge(sprites);
        }
        updateLook();
    }

    /**
     * Griffure dressée face à la cible (trois coups en diagonale dans la texture), un peu penchée vers l'avant
     * pour rester lisible d'en haut. Le miroir de la patte droite se fait sur la texture (voir {@link #mirrored}).
     */
    private static Quaternionf slashFacing(double fx, double fz) {
        Vector3f f = new Vector3f((float) fx, 0F, (float) fz);
        if (f.lengthSquared() < 1e-6F) {
            f.set(0F, 0F, 1F);
        }
        f.normalize();
        Vector3f x = new Vector3f(-f.z, 0F, f.x); // côté
        Vector3f y = new Vector3f(0F, 1F, 0F); // haut
        Vector3f z = new Vector3f(-f.x, 0F, -f.z); // normale vers le dragon (repère direct)
        Quaternionf q = new Quaternionf().setFromNormalized(new Matrix3f(x.x, x.y, x.z, y.x, y.y, y.z, z.x, z.y, z.z));
        q.rotateX(-0.35F); // penchée vers l'avant
        return q;
    }

    @Override
    protected float getU0() {
        return mirrored ? super.getU1() : super.getU0();
    }

    @Override
    protected float getU1() {
        return mirrored ? super.getU0() : super.getU1();
    }

    private void updateLook() {
        float life = Mth.clamp(age / (float) lifetime, 0F, 1F);
        switch (kind) {
            case SLASH -> {
                setSprite(sprites.get(Math.min(age, 3), 3)); // se trace en 4 images
                quadSize = startSize * (1F + life * 0.15F);
                alpha = life < 0.45F ? 1F : 1F - (life - 0.45F) / 0.55F;
                setColor(1F, Mth.lerp(life, 0.75F, 0.3F), Mth.lerp(life, 0.35F, 0.08F)); // blanc chaud -> rouge
            }
            case WAVE -> {
                setSpriteFromAge(sprites);
                float t = 1F - (1F - life) * (1F - life); // part vite puis ralentit
                quadSize = startSize + (waveRadius - startSize) * t;
                alpha = 0.9F * (1F - life);
            }
            case DUST -> {
                setSpriteFromAge(sprites);
                quadSize = startSize * (1F + life * 1.0F);
                alpha = 0.5F * (life < 0.2F ? life / 0.2F : 1F - (life - 0.2F) / 0.8F);
            }
            default -> alpha = life < 0.8F ? 1F : 1F - (life - 0.8F) / 0.2F;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (kind == Kind.DEBRIS) {
            oRoll = roll;
            if (!onGround) {
                roll += spin;
            }
        }
        updateLook();
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        if (facing == null) {
            super.render(buffer, camera, partialTick);
            return;
        }
        // à plat : visible des deux côtés
        renderRotatedQuad(buffer, camera, facing, partialTick);
        renderRotatedQuad(buffer, camera, new Quaternionf(facing).rotateX(Mth.PI), partialTick);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return kind == Kind.SLASH ? 0xF000F0 : super.getLightColor(partialTick);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public record Provider(SpriteSet sprites, Kind kind) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new DragonCombatParticle(level, x, y, z, vx, vy, vz, sprites, kind);
        }
    }

    @EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
    static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        static void onRegisterProviders(RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(ModParticles.CLAW_SLASH.get(), s -> new Provider(s, Kind.SLASH));
            event.registerSpriteSet(ModParticles.STOMP_WAVE.get(), s -> new Provider(s, Kind.WAVE));
            event.registerSpriteSet(ModParticles.STOMP_DUST.get(), s -> new Provider(s, Kind.DUST));
            event.registerSpriteSet(ModParticles.STOMP_DEBRIS.get(), s -> new Provider(s, Kind.DEBRIS));
        }
    }
}
