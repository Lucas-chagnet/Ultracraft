package com.ultracraft.movement;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Réglages des mouvements de V1 (partagés client / serveur).
 * Les durées sont en ticks (20 ticks = 1 seconde), les vitesses en blocs par tick.
 */
public final class V1Movement {
    /** Transformation qui a accès à ces mouvements. */
    public static final String TRANSFORMATION_ID = "v1";

    /** Nombre de barres d'endurance. */
    public static final float STAMINA_MAX = 3F;
    /** Endurance regagnée par tick (1/16 = une barre en 0,8 s). */
    public static final float STAMINA_REGEN_PER_TICK = 1F / 16F;
    /** Coût d'un dash. */
    public static final float DASH_COST = 1F;

    /** Durée du dash. */
    public static final int DASH_TICKS = 5;
    /** Vitesse pendant le dash (5 ticks x 1,4 = 7 blocs). */
    public static final double DASH_SPEED = 1.4;
    /** Vitesse gardée à la fin du dash, pour ne pas s'arrêter net. */
    public static final double DASH_END_SPEED = 0.35;
    /** Vitesse horizontale d'un saut pendant le dash (dash-jump). */
    public static final double DASH_JUMP_SPEED = 1.1;
    /** Invulnérabilité donnée par le dash (un peu plus longue que le dash). */
    public static final int DASH_INVULNERABLE_TICKS = 7;

    /** Vitesse de la glissade (le sprint vanilla fait environ 0,28). */
    public static final double SLIDE_SPEED = 0.55;
    /** Vitesse horizontale d'un saut pendant la glissade (slide-jump : saut en longueur). */
    public static final double SLIDE_JUMP_SPEED = 0.75;

    /** Nombre de wall jumps avant de devoir retoucher le sol. */
    public static final int WALL_JUMPS_MAX = 3;
    /** Vitesse verticale d'un wall jump (un saut normal = 0,42). */
    public static final double WALL_JUMP_UP = 0.6;
    /** Vitesse horizontale qui éloigne du mur. */
    public static final double WALL_JUMP_PUSH = 0.5;
    /** Vitesse de chute maximale en glissant contre un mur. */
    public static final double WALL_SLIDE_SPEED = 0.08;
    /** Distance (blocs) à laquelle un mur compte comme touché. */
    public static final double WALL_CHECK_DISTANCE = 0.1;

    private V1Movement() {
    }

    public static boolean isV1(String transformationId) {
        return TRANSFORMATION_ID.equals(transformationId);
    }

    /**
     * Direction horizontale qui s'éloigne du mur touché (normalisée), ou null si aucun mur
     * n'est à moins de {@link #WALL_CHECK_DISTANCE} sur les côtés.
     */
    public static Vec3 wallNormal(Player player) {
        AABB box = player.getBoundingBox();
        double d = WALL_CHECK_DISTANCE;
        double x = 0;
        double z = 0;
        if (!player.level().noCollision(player, box.move(d, 0, 0))) {
            x -= 1;
        }
        if (!player.level().noCollision(player, box.move(-d, 0, 0))) {
            x += 1;
        }
        if (!player.level().noCollision(player, box.move(0, 0, d))) {
            z -= 1;
        }
        if (!player.level().noCollision(player, box.move(0, 0, -d))) {
            z += 1;
        }
        if (x == 0 && z == 0) {
            return null;
        }
        return new Vec3(x, 0, z).normalize();
    }
}
