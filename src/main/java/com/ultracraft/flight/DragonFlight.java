package com.ultracraft.flight;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Physique de vol de l'Astrévore, partagée par le dragon chevauché et par le joueur qui porte ses ailes :
 * le cap suit le regard avec du retard (plus large à grande vitesse), la poussée vient de l'avant, les ailes
 * réorientent l'élan dans l'axe du corps, portent selon la vitesse, et le poids fait accélérer en piqué.
 * Tout est par tick, en blocs.
 */
public final class DragonFlight {
    public static final double FLY_GRAVITY = 0.05;
    /** Vitesse à partir de laquelle les ailes portent tout le poids (vol à plat sans perdre d'altitude). */
    public static final double LIFT_SPEED = 0.7;
    public static final double THRUST = 0.045;
    public static final double BOOST_THRUST = 0.12;
    /** Battement d'ailes (touche saut) : pour décoller ou monter sans élan. */
    public static final double FLAP = 0.09;
    public static final double AIR_DRAG = 0.985;
    public static final double BRAKE_DRAG = 0.9;
    public static final double MAX_FLY_SPEED = 3.2;
    /** Vitesse de chute max quand on plane sans élan (ailes ouvertes). */
    public static final double GLIDE_FALL = 0.3;
    /** Virage : rapide à basse vitesse, large à pleine vitesse (degrés par tick). */
    public static final float TURN_SLOW = 9F;
    public static final float TURN_FAST = 5.5F;
    /** Le nez ne monte ni ne descend au-delà (degrés ; positif = vers le bas). */
    public static final float NOSE_UP = -70F;
    public static final float NOSE_DOWN = 75F;
    /**
     * Piqué : le poids accélère le long de la trajectoire (par tick, en piqué vertical), jusqu'à
     * DIVE_MAX_SPEED ; en remontant sans pousser, on perd de la vitesse. Redresser après un piqué garde
     * l'élan : c'est la ressource qui sert à remonter.
     */
    public static final double DIVE_GAIN = 0.05;
    public static final double DIVE_MAX_SPEED = 4.6;
    /** Glissade sur le côté (touches gauche / droite), en blocs par tick. */
    public static final double SLIDE_SPEED = 0.45;

    private DragonFlight() {
    }

    /** Vitesse de virage (degrés par tick) du cap gauche / droite à cette vitesse. */
    public static float turnRate(double speed) {
        return (float) Mth.lerp(Math.min(1.0, speed / 2.0), TURN_SLOW, TURN_FAST);
    }

    /** Le nez suit le regard (un peu en retard), sans dépasser les limites. */
    public static float approachNose(float nose, float lookPitch, float turnRate) {
        return Mth.approachDegrees(nose, Mth.clamp(lookPitch, NOSE_UP, NOSE_DOWN), Math.max(2F, turnRate * 0.7F));
    }

    /**
     * Un tick de vol : poussée (avancer / freiner, boost), battement d'ailes, élan réorienté dans l'axe du
     * corps, portance selon la vitesse, piqué, frottement de l'air, vitesse max et chute plafonnée en plané.
     *
     * @param pitch       tangage du corps (positif : nez vers le bas)
     * @param yaw         cap du corps
     * @param forward     avancer (+1) / freiner (-1)
     * @param thrustScale multiplie la poussée (1 = normal ; le dragon y ajoute son élan de ligne droite)
     * @param maxSpeed    vitesse max hors piqué (MAX_FLY_SPEED, ou plus avec l'élan du dragon)
     */
    public static Vec3 step(Vec3 v, float pitch, float yaw, float forward, boolean up, boolean boost,
                            double thrustScale, double maxSpeed) {
        Vec3 heading = Vec3.directionFromRotation(pitch, yaw);
        if (forward > 0) {
            v = v.add(heading.scale((boost ? BOOST_THRUST : THRUST) * thrustScale * forward));
        }
        if (up) {
            v = v.add(0, FLAP, 0);
        }
        // les ailes réorientent l'élan dans l'axe du corps (comme un avion) : en piqué on garde sa vitesse
        double speed = v.length();
        if (speed > 0.05) {
            double grip = 0.12 * Math.min(1.0, speed / LIFT_SPEED);
            v = v.add(heading.scale(speed).subtract(v).scale(grip));
        }
        // gravité, et portance des ailes selon la vitesse horizontale ; en vol propulsé, monter ou descendre
        // ne fait ni perdre ni gagner de vitesse
        double horizontal = Math.sqrt(v.x * v.x + v.z * v.z);
        double lift = forward > 0 ? FLY_GRAVITY : FLY_GRAVITY * Math.min(1.1, horizontal / LIFT_SPEED);
        v = v.add(0, lift - FLY_GRAVITY, 0);
        // piqué : le poids accélère le long de la trajectoire ; en remontant sans pousser, on ralentit
        if (pitch > 10F || pitch < -10F && forward <= 0) {
            v = v.add(heading.scale(DIVE_GAIN * Mth.sin(pitch * Mth.DEG_TO_RAD)));
        }
        // frottement de l'air (freins en reculant), vitesse max, chute plafonnée quand on plane
        v = v.scale(forward < 0 ? BRAKE_DRAG : AIR_DRAG);
        double dive = Mth.clamp((pitch - 15F) / 45F, 0F, 1F);
        double max = Math.max(maxSpeed, Mth.lerp(dive, MAX_FLY_SPEED, DIVE_MAX_SPEED));
        if (v.length() > max) {
            v = v.normalize().scale(Math.max(max, v.length() * 0.97)); // au-dessus : ralentit en douceur
        }
        if (!boost && v.y < -GLIDE_FALL && pitch < 30F) {
            v = new Vec3(v.x, Mth.lerp(0.2, v.y, -GLIDE_FALL), v.z);
        }
        return v;
    }

    /** Glissade : se rapproche de la touche gauche / droite (positif = gauche, comme les touches). */
    public static double slide(double slide, float strafe) {
        return slide + (strafe * SLIDE_SPEED - slide) * 0.25;
    }

    /** Pas de côté pour ce cap (vers la gauche si positif). */
    public static Vec3 sideways(float yaw, double amount) {
        float rad = yaw * Mth.DEG_TO_RAD;
        return new Vec3(Mth.cos(rad) * amount, 0, Mth.sin(rad) * amount);
    }
}
