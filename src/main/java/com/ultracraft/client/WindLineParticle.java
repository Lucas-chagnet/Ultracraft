package com.ultracraft.client;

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
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

/**
 * Traînée de vent : un trait fin et pâle, immobile dans l'air, étiré dans le sens du vol. Le dragon
 * fonce à travers, si bien qu'elles filent autour du cavalier : plus il va vite, plus elles sont longues.
 * La vitesse donnée à la particule ne la fait pas bouger : elle donne la direction et la longueur du trait.
 */
public class WindLineParticle extends TextureSheetParticle {
    private static final float WIDTH = 0.07F;
    private static final float MAX_ALPHA = 0.4F;
    private final Vector3f dir;
    private final float length;

    protected WindLineParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                               SpriteSet sprites) {
        super(level, x, y, z);
        double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
        dir = speed < 1e-4 ? new Vector3f(0, 0, 1) : new Vector3f((float) (vx / speed), (float) (vy / speed), (float) (vz / speed));
        length = (float) Mth.clamp(speed * 1.8, 1.5, 10.0);
        xd = 0;
        yd = 0;
        zd = 0;
        gravity = 0F;
        hasPhysics = false;
        lifetime = 8 + random.nextInt(5);
        alpha = 0F;
        pickSprite(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        float life = age / (float) lifetime;
        alpha = MAX_ALPHA * Mth.sin(life * Mth.PI); // apparaît puis s'efface
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        Vec3 cam = camera.getPosition();
        Vector3f head = new Vector3f((float) (Mth.lerp(partialTick, xo, x) - cam.x),
                (float) (Mth.lerp(partialTick, yo, y) - cam.y), (float) (Mth.lerp(partialTick, zo, z) - cam.z));
        Vector3f tail = new Vector3f(dir).mul(-length).add(head);
        // largeur perpendiculaire au trait et au regard : le trait est toujours vu de face
        Vector3f mid = new Vector3f(head).add(tail).mul(0.5F);
        Vector3f side = new Vector3f(dir).cross(mid);
        if (side.lengthSquared() < 1e-6F) {
            return; // trait pile dans l'axe du regard : rien à voir
        }
        side.normalize().mul(WIDTH * 0.5F);
        float u0 = getU0(), u1 = getU1(), v0 = getV0(), v1 = getV1();
        int light = getLightColor(partialTick);
        Vector3f[] quad = { new Vector3f(head).add(side), new Vector3f(head).sub(side),
                new Vector3f(tail).sub(side), new Vector3f(tail).add(side) };
        float[][] uv = { { u1, v0 }, { u1, v1 }, { u0, v1 }, { u0, v0 } };
        for (int i = 0; i < 4; i++) { // une face...
            vertex(buffer, quad[i], uv[i], light);
        }
        for (int i = 3; i >= 0; i--) { // ...et l'autre, pour qu'il se voie quel que soit le sens
            vertex(buffer, quad[i], uv[i], light);
        }
    }

    private void vertex(VertexConsumer buffer, Vector3f p, float[] uv, int light) {
        buffer.addVertex(p.x, p.y, p.z).setUv(uv[0], uv[1]).setColor(rCol, gCol, bCol, alpha).setLight(light);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new WindLineParticle(level, x, y, z, vx, vy, vz, sprites);
        }
    }

    @EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
    static final class Registration {
        private Registration() {
        }

        @SubscribeEvent
        static void onRegisterProviders(RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(ModParticles.WIND_LINE.get(), Provider::new);
        }
    }
}
