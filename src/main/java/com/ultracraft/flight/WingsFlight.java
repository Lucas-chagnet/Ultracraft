package com.ultracraft.flight;

import com.ultracraft.combat.AstrevoreWingsItem;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Vol avec les ailes d'Astrévore : quand le joueur plane avec (comme avec des élytres), son mouvement suit
 * la physique du dragon ({@link DragonFlight}) à la place de celle des élytres. Comme sur le dragon :
 * avancer pousse, reculer freine, saut bat des ailes, sprint allume les réacteurs à fond, gauche / droite
 * font glisser sur le côté, on accélère en piqué et le cap suit le regard avec un peu de retard. Sans
 * l'élan de la ligne droite (ni météorite) ni les esquives en tonneau du dragon.
 * <p>
 * Calculé chez le joueur qui vole (son client décide de ses mouvements, comme pour les élytres), appelé au
 * début de {@code LivingEntity#travel} par {@code LivingEntityMixin}.
 */
public final class WingsFlight {
    /** Touches du joueur local, remplies chaque tick côté client : battre des ailes, réacteurs à fond. */
    public static boolean up;
    public static boolean boost;
    /** Cap du corps (il suit le regard avec du retard), glissade : joueur local seulement. */
    private static float headingYaw;
    private static float headingPitch;
    private static boolean wasFlying;
    private static double slide;

    private WingsFlight() {
    }

    public static boolean wearsWings(Player player) {
        return player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof AstrevoreWingsItem;
    }

    /** Vrai si ce joueur (le joueur local) vole en ce moment avec les ailes. */
    public static boolean isWingFlying(LivingEntity entity) {
        return entity instanceof Player player && player.isLocalPlayer() && player.isFallFlying()
                && wearsWings(player);
    }

    /**
     * Au début de {@code LivingEntity#travel} : fait voler le joueur local avec la physique du dragon.
     *
     * @return vrai si c'est fait (le vol des élytres est alors sauté)
     */
    public static boolean travel(LivingEntity entity) {
        if (!isWingFlying(entity)) {
            if (entity instanceof Player player && player.isLocalPlayer()) {
                wasFlying = false;
            }
            return false;
        }
        Player player = (Player) entity;
        Vec3 v = player.getDeltaMovement();
        if (!wasFlying) { // on vient d'ouvrir les ailes : le corps part dans la direction du regard
            wasFlying = true;
            headingYaw = player.getYRot();
            headingPitch = Mth.clamp(player.getXRot(), DragonFlight.NOSE_UP, DragonFlight.NOSE_DOWN);
            slide = 0;
        }
        float turn = DragonFlight.turnRate(v.length());
        headingYaw = Mth.approachDegrees(headingYaw, player.getYRot(), turn);
        headingPitch = DragonFlight.approachNose(headingPitch, player.getXRot(), turn);
        v = DragonFlight.step(v, headingPitch, headingYaw, player.zza, up, boost, 1.0, DragonFlight.MAX_FLY_SPEED);
        player.setDeltaMovement(v);
        slide = DragonFlight.slide(slide, player.xxa);
        player.move(MoverType.SELF, v.add(DragonFlight.sideways(headingYaw, slide)));
        if (player.horizontalCollision) {
            player.setDeltaMovement(player.getDeltaMovement().multiply(0.3, 1, 0.3));
        }
        if (player.getDeltaMovement().y > -0.5) {
            player.fallDistance = 1F; // comme avec des élytres : pas de dégâts de chute tant qu'on ne pique pas
        }
        player.calculateEntityAnimation(true);
        return true;
    }
}
