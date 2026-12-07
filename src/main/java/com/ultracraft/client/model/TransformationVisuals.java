package com.ultracraft.client.model;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Réglages visuels de chaque transformation (côté client).
 * Le modèle est lu depuis assets/ultracraft/transformations/&lt;id&gt;.bbmodel.
 */
public final class TransformationVisuals {

    /**
     * @param scale            taille du modèle (1 = taille Blockbench, 1 pixel = 1/16 de bloc)
     * @param headBone         os qui suit le regard du joueur
     * @param rightLegBone     jambe droite (balancement automatique si pas d'animation de course)
     * @param leftLegBone      jambe gauche
     * @param rightArmBone     bras droit (aussi affiché en vue 1re personne)
     * @param rightShoulder    épaule droite, point de rotation du bras (coordonnées Blockbench)
     * @param leftArmBone      bras gauche
     * @param leftShoulder     épaule gauche
     * @param idleAnimations   noms possibles de l'animation au repos (la 1re trouvée dans le .bbmodel est utilisée)
     * @param runAnimations    noms possibles de l'animation de course
     * @param attackAnimations noms possibles de l'animation de coup
     * @param handScale        taille du bras en vue 1re personne
     * @param idleSpeed        vitesse de l'animation idle (1 = normale, 0.25 = 4 fois plus lente)
     * @param fixedUnderHead   os enfants de la tête qui ne tournent pas avec le regard (ex : le cou)
     * @param headPivot        point autour duquel la tête tourne (coordonnées Blockbench, ici le haut du cou)
     * @param runSpeed         vitesse de l'animation de course (1 = normale, 4.5 = 450 %)
     * @param dashAnimations   noms possibles de l'animation de dash
     * @param wallJumpAnimations  noms possibles de l'animation de wall jump (jouée une fois)
     * @param wallSlideAnimations noms possibles de l'animation de glissade contre un mur (en boucle)
     * @param slideAnimations     noms possibles de l'animation de glissade au sol (en boucle)
     * @param attackSpeed         vitesse de l'animation de coup (2.5 = 250 %)
     * @param revolverBone        os du revolver, caché quand le revolver est rangé
     * @param parryAnimations     noms possibles de l'animation de parry (jouée quand un projectile est renvoyé)
     * @param revolverAnimations  noms possibles de l'animation du revolver (1re image = arme en main, jouée à chaque tir)
     * @param mirrored            modèle dessiné en miroir (gauche et droite inversées, animations comprises)
     */
    public record Visual(float scale,
                         String headBone,
                         String rightLegBone, String leftLegBone,
                         String rightArmBone, float[] rightShoulder,
                         String leftArmBone, float[] leftShoulder,
                         List<String> idleAnimations,
                         List<String> runAnimations,
                         List<String> attackAnimations,
                         float handScale,
                         float idleSpeed,
                         List<String> fixedUnderHead,
                         float[] headPivot,
                         float runSpeed,
                         List<String> dashAnimations,
                         List<String> wallJumpAnimations,
                         List<String> wallSlideAnimations,
                         List<String> slideAnimations,
                         float attackSpeed,
                         boolean mirrored,
                         List<String> parryAnimations,
                         String revolverBone,
                         List<String> revolverAnimations) {

        /** Animation du revolver : sa 1re image est la pose arme en main, jouée en entier à chaque tir. */
        public BbAnimation revolver(BbModel model) {
            return find(model, revolverAnimations);
        }

        public BbAnimation idle(BbModel model) {
            return find(model, idleAnimations);
        }

        public BbAnimation run(BbModel model) {
            return find(model, runAnimations);
        }

        public BbAnimation attack(BbModel model) {
            return find(model, attackAnimations);
        }

        public BbAnimation dash(BbModel model) {
            return find(model, dashAnimations);
        }

        public BbAnimation wallJump(BbModel model) {
            return find(model, wallJumpAnimations);
        }

        public BbAnimation slide(BbModel model) {
            return find(model, slideAnimations);
        }

        public BbAnimation parry(BbModel model) {
            return find(model, parryAnimations);
        }

        public BbAnimation wallSlide(BbModel model) {
            return find(model, wallSlideAnimations);
        }

        private static BbAnimation find(BbModel model, List<String> names) {
            for (String name : names) {
                BbAnimation anim = model.animation(name);
                if (anim != null) {
                    return anim;
                }
            }
            return null;
        }
    }

    private static final Map<String, Visual> VISUALS = new HashMap<>();

    static {
        VISUALS.put("v1", new Visual(
                1.6F,
                "head",
                "legs", "legsgauche",
                "harmsdroit", new float[] { -1.9F, 10.8F, -1.7F },
                "harmsgauche", new float[] { 1.9F, 10.8F, -1.7F },
                List.of("idle"),
                List.of("course", "run", "walk"),
                List.of("hit", "punch", "coup", "attack", "animation"),
                1.3F,
                0.25F,
                List.of("cou"),
                new float[] { 0F, 13.05F, -1.5F },
                4.5F,
                List.of("dash"),
                List.of("walljump", "wall_jump"),
                List.of("wallslide", "wall_slide"),
                List.of("slide", "glissade"),
                2.5F,
                true,
                List.of("parry"),
                "revolver",
                List.of("revolver")));
    }

    private TransformationVisuals() {
    }

    public static Visual get(String transformationId) {
        return VISUALS.get(transformationId);
    }
}
