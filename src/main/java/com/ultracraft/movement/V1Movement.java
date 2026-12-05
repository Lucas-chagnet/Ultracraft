package com.ultracraft.movement;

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

    private V1Movement() {
    }

    public static boolean isV1(String transformationId) {
        return TRANSFORMATION_ID.equals(transformationId);
    }
}
