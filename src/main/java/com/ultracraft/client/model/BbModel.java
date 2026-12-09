package com.ultracraft.client.model;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.resources.ResourceLocation;

/**
 * Modèle Blockbench chargé directement depuis un fichier .bbmodel.
 * Coordonnées en pixels, espace Blockbench (Y vers le haut, le modèle regarde vers +Z).
 */
public final class BbModel {
    private final List<Bone> roots;
    private final Map<String, Bone> bonesByName = new HashMap<>();
    private final Map<String, BbAnimation> animations;
    private final ResourceLocation texture;

    BbModel(List<Bone> roots, Map<String, BbAnimation> animations, ResourceLocation texture) {
        this.roots = roots;
        this.animations = animations;
        this.texture = texture;
        roots.forEach(this::index);
        bonesByName.values().forEach(b -> b.blendCenter = findBlendCenter(b));
    }

    /**
     * Point autour duquel un os tourne « en vrai » pendant un fondu. Si son pivot est à l'origine
     * (0, 0, 0 : aux pieds), on prend le premier pivot non nul de ses enfants (ex : l'épaule).
     */
    private static float[] findBlendCenter(Bone bone) {
        if (!isOrigin(bone.pivot)) {
            return bone.pivot;
        }
        for (Bone child : bone.children) {
            float[] c = findBlendCenter(child);
            if (!isOrigin(c)) {
                return c;
            }
        }
        return bone.pivot;
    }

    private static boolean isOrigin(float[] p) {
        return Math.abs(p[0]) < 1e-4F && Math.abs(p[1]) < 1e-4F && Math.abs(p[2]) < 1e-4F;
    }

    private void index(Bone bone) {
        bonesByName.put(bone.name, bone);
        bone.children.forEach(this::index);
    }

    public ResourceLocation texture() {
        return texture;
    }

    public BbAnimation animation(String name) {
        return animations.get(name);
    }

    public Bone bone(String name) {
        return bonesByName.get(name);
    }

    /** Retire d'une pose un os et tous ses enfants (ils prendront la pose des couches en dessous). */
    public void removeFromPose(String name, Map<Bone, float[]> pose) {
        Bone bone = name == null ? null : bonesByName.get(name);
        if (bone != null) {
            removeTree(bone, pose);
        }
    }

    /** Ne garde dans une pose qu'un os et ses enfants (le reste prendra la pose des couches en dessous). */
    public void retainOnly(String name, Map<Bone, float[]> pose) {
        Bone bone = name == null ? null : bonesByName.get(name);
        if (bone == null) {
            pose.clear();
            return;
        }
        Map<Bone, float[]> kept = new java.util.HashMap<>();
        keepTree(bone, pose, kept);
        pose.clear();
        pose.putAll(kept);
    }

    private static void keepTree(Bone bone, Map<Bone, float[]> from, Map<Bone, float[]> to) {
        if (from.containsKey(bone)) {
            to.put(bone, from.get(bone));
        }
        for (Bone child : bone.children) {
            keepTree(child, from, to);
        }
    }

    private static void removeTree(Bone bone, Map<Bone, float[]> pose) {
        pose.remove(bone);
        for (Bone child : bone.children) {
            removeTree(child, pose);
        }
    }

    /** Remet toutes les poses animées à zéro (à appeler avant chaque image). */
    public void resetPose() {
        bonesByName.values().forEach(Bone::reset);
    }

    /** Remet certains os à leur pose de repos (ex : avant d'y jouer l'animation de coup). */
    public void resetBones(Iterable<String> names) {
        for (String name : names) {
            Bone bone = bonesByName.get(name);
            if (bone != null) {
                bone.reset();
            }
        }
    }

    /**
     * Fondu entre deux poses (voir {@link BbAnimation#pose}) : les rotations sont mélangées
     * par quaternions (slerp), ce qui évite que les membres partent dans tous les sens
     * quand on mélange des angles d'Euler très différents.
     * @param weight 0 = pose a, 1 = pose b
     */
    public void blendPoses(Map<Bone, float[]> a, Map<Bone, float[]> b, float weight) {
        blendPoses(a, b, weight, List.of(), new float[0]);
    }

    /**
     * Comme {@link #blendPoses(Map, Map, float)}, puis fondu du résultat vers d'autres poses,
     * l'une après l'autre (ex : glissade murale, wall jump, dash par-dessus idle/course).
     * Les os absents d'une couche gardent le résultat des couches du dessous.
     * @param overlayWeights pour chaque couche : 0 = invisible, 1 = remplace le dessous
     */
    public void blendPoses(Map<Bone, float[]> a, Map<Bone, float[]> b, float weight,
                           List<Map<Bone, float[]>> overlays, float[] overlayWeights) {
        int n = overlays.size();
        for (Bone root : roots) {
            Quaternionf[] layers = new Quaternionf[n];
            Quaternionf[] stages = new Quaternionf[n + 1];
            for (int i = 0; i < n; i++) {
                layers[i] = new Quaternionf();
            }
            for (int i = 0; i <= n; i++) {
                stages[i] = new Quaternionf();
            }
            blendBone(root, a, b, weight, overlays, overlayWeights, new Quaternionf(), new Quaternionf(), layers, stages);
        }
    }

    /**
     * Les rotations sont mélangées dans le repère du monde (orientation finale de chaque morceau),
     * puis reconverties en rotation locale par rapport au parent déjà mélangé. Ainsi, quand une
     * animation fait tourner un parent et compense avec ses enfants, le membre va directement
     * d'une pose à l'autre au lieu de partir en l'air au milieu du fondu.
     * @param parentLayers  orientation du parent dans chaque couche, seule
     * @param parentStages  orientation du parent après chaque étape du mélange (0 = a/b, i+1 = après la couche i)
     */
    private static void blendBone(Bone bone, Map<Bone, float[]> a, Map<Bone, float[]> b, float weight,
                                  List<Map<Bone, float[]>> overlays, float[] overlayWeights,
                                  Quaternionf parentA, Quaternionf parentB,
                                  Quaternionf[] parentLayers, Quaternionf[] parentStages) {
        int n = overlays.size();
        float[] zero = new float[6];
        float[] pa = a.getOrDefault(bone, zero);
        float[] pb = b.getOrDefault(bone, zero);
        Quaternionf qa = bone.eulerToQuat(pa);
        Quaternionf qb = bone.eulerToQuat(pb);
        Quaternionf globalA = new Quaternionf(parentA).mul(qa);
        Quaternionf globalB = new Quaternionf(parentB).mul(qb);
        Quaternionf[] layers = new Quaternionf[n];
        Quaternionf[] stages = new Quaternionf[n + 1];
        stages[0] = new Quaternionf(globalA).slerp(globalB, weight);
        Quaternionf local = new Quaternionf(parentStages[0]).conjugate().mul(stages[0]);
        // Un os transforme x en R(x - pivot) + pivot + offset. On réécrit cela comme une rotation
        // autour de son vrai centre (ex : l'épaule) plus un déplacement t, et on mélange t.
        // Sinon, pour un os pivotant aux pieds, le décalage qui compense la rotation est mélangé
        // en ligne droite alors que la rotation suit un arc : le membre se décroche et monte.
        Vector3f t = centerTranslation(bone, qa, pa).lerp(centerTranslation(bone, qb, pb), weight);

        for (int i = 0; i < n; i++) {
            // Couche i : un os qu'elle n'anime pas garde le résultat des couches du dessous
            float[] pc = overlays.get(i).get(bone);
            float w = overlayWeights[i];
            Quaternionf qc = pc != null ? bone.eulerToQuat(pc) : new Quaternionf(local);
            Vector3f tc = pc != null ? centerTranslation(bone, qc, pc) : new Vector3f(t);
            layers[i] = new Quaternionf(parentLayers[i]).mul(qc);
            stages[i + 1] = w <= 0F ? new Quaternionf(stages[i]) : new Quaternionf(stages[i]).slerp(layers[i], w);
            local = new Quaternionf(parentStages[i + 1]).conjugate().mul(stages[i + 1]);
            t = new Vector3f(t).lerp(tc, w);
        }

        // offset = t - R(centre - pivot) - pivot + centre
        Quaternionf q = local;
        float[] ce = bone.blendCenter, p = bone.pivot;
        Vector3f rc = q.transform(new Vector3f(ce[0] - p[0], ce[1] - p[1], ce[2] - p[2]));
        bone.poseRotation = q;
        bone.offset[0] += t.x - rc.x - p[0] + ce[0];
        bone.offset[1] += t.y - rc.y - p[1] + ce[1];
        bone.offset[2] += t.z - rc.z - p[2] + ce[2];

        for (Bone child : bone.children) {
            blendBone(child, a, b, weight, overlays, overlayWeights, globalA, globalB, layers, stages);
        }
    }

    /** t = R(c - pivot) + pivot + offset - c : déplacement du centre c pour une pose donnée. */
    private static Vector3f centerTranslation(Bone bone, Quaternionf q, float[] pose) {
        float[] c = bone.blendCenter, p = bone.pivot;
        Vector3f v = q.transform(new Vector3f(c[0] - p[0], c[1] - p[1], c[2] - p[2]));
        return v.add(p[0] + pose[3] - c[0], p[1] + pose[4] - c[1], p[2] + pose[5] - c[2]);
    }

    /** Dessine un seul os et ses enfants (ex : le bras en vue 1re personne). */
    public void renderBone(String name, PoseStack poseStack, VertexConsumer consumer, int light, int overlay) {
        Bone bone = bonesByName.get(name);
        if (bone != null) {
            bone.render(poseStack, consumer, light, overlay);
        }
    }

    public void render(PoseStack poseStack, VertexConsumer consumer, int light, int overlay) {
        for (Bone root : roots) {
            root.render(poseStack, consumer, light, overlay);
        }
    }

    /** Une face (4 sommets) déjà placée dans l'espace du modèle. */
    record Quad(float[][] positions, float[][] uvs, float[] normal) {
    }

    /** Un os (groupe Blockbench). */
    public static final class Bone {
        final String name;
        final float[] pivot;
        final float[] restRotation;
        final List<Quad> quads;
        final List<Bone> children;

        // Pose de l'image courante (en degrés / pixels, espace Blockbench)
        public final float[] rotation = new float[3];
        public final float[] offset = new float[3];
        /** Échelle animée autour du pivot (1 = taille normale). */
        public final float[] scale = { 1F, 1F, 1F };
        /** Rotation supplémentaire autour d'un autre point que le pivot (ex : épaule). */
        float extraPitch;
        float[] extraPivot;
        /** Rotation du regard (degrés), appliquée autour du pivot de l'os. */
        float lookPitch;
        float lookYaw;
        /** Point autour duquel tourne le regard (null = pivot de l'os). */
        float[] lookPivot;
        /** Si vrai, cet os ne suit pas la rotation du regard de son parent (ex : le cou sous la tête). */
        boolean ignoreParentLook;
        /** Os caché (lui et ses enfants ne sont pas dessinés), ex : une arme rangée. */
        boolean hidden;
        /** Objet dessiné dans le repère de cet os (ex : une arme tenue en main), null si aucun. */
        java.util.function.Consumer<PoseStack> attachment;
        /** Rotation issue d'un fondu (remplace {@link #rotation} si non nulle). */
        Quaternionf poseRotation;
        /** Vrai centre de rotation pour les fondus (voir {@link BbModel#findBlendCenter}). */
        float[] blendCenter;

        Bone(String name, float[] pivot, float[] restRotation, List<Quad> quads, List<Bone> children) {
            this.name = name;
            this.pivot = pivot;
            this.restRotation = restRotation;
            this.quads = quads;
            this.children = children;
        }

        void reset() {
            System.arraycopy(restRotation, 0, rotation, 0, 3);
            offset[0] = offset[1] = offset[2] = 0;
            scale[0] = scale[1] = scale[2] = 1F;
            extraPitch = 0;
            extraPivot = null;
            lookPitch = 0;
            lookYaw = 0;
            poseRotation = null;
        }

        /** Rotation de repos + rotation animée (degrés) en quaternion, ordre Z * Y * X. */
        Quaternionf eulerToQuat(float[] delta) {
            return new Quaternionf().rotationZYX(
                    (float) Math.toRadians(restRotation[2] + delta[2]),
                    (float) Math.toRadians(restRotation[1] + delta[1]),
                    (float) Math.toRadians(restRotation[0] + delta[0]));
        }

        /** Oriente l'os selon le regard (degrés). Les enfants marqués {@link #ignoreParentLook} ne suivent pas. */
        public void setLook(float pitch, float yaw, float[] pivotPoint) {
            lookPitch = pitch;
            lookYaw = yaw;
            lookPivot = pivotPoint;
        }

        public void setHidden(boolean hidden) {
            this.hidden = hidden;
        }

        /** Dessine quelque chose qui suit cet os (null pour retirer). */
        public void setAttachment(java.util.function.Consumer<PoseStack> attachment) {
            this.attachment = attachment;
        }

        public void setIgnoreParentLook(boolean ignore) {
            ignoreParentLook = ignore;
        }

        /** Fait pivoter l'os sur l'axe X (degrés) autour d'un point donné (coordonnées Blockbench). */
        public void addPitchAround(float degrees, float[] point) {
            extraPitch += degrees;
            extraPivot = point;
        }

        void render(PoseStack poseStack, VertexConsumer consumer, int light, int overlay) {
            if (hidden && attachment == null) {
                return;
            }
            poseStack.pushPose();
            if (extraPitch != 0 && extraPivot != null) {
                poseStack.translate(extraPivot[0], extraPivot[1], extraPivot[2]);
                poseStack.mulPose(new Quaternionf().rotationX((float) Math.toRadians(extraPitch)));
                poseStack.translate(-extraPivot[0], -extraPivot[1], -extraPivot[2]);
            }

            boolean hasLook = lookPitch != 0 || lookYaw != 0;
            if (hasLook) {
                // Enfants qui ne suivent pas le regard : rendus avec la pose de l'os sans la rotation du regard
                poseStack.pushPose();
                applyOwnTransform(poseStack);
                for (Bone child : children) {
                    if (child.ignoreParentLook) {
                        child.render(poseStack, consumer, light, overlay);
                    }
                }
                poseStack.popPose();

                float[] base = lookPivot != null ? lookPivot : pivot;
                float px = base[0] + offset[0], py = base[1] + offset[1], pz = base[2] + offset[2];
                poseStack.translate(px, py, pz);
                poseStack.mulPose(new Quaternionf()
                        .rotationY((float) Math.toRadians(lookYaw))
                        .rotateX((float) Math.toRadians(lookPitch)));
                poseStack.translate(-px, -py, -pz);
            }
            applyOwnTransform(poseStack);

            if (hidden) {
                // os caché (ex : avant-bras remplacé par une arme) : seulement son point d'accroche
                attachment.accept(poseStack);
                poseStack.popPose();
                return;
            }
            PoseStack.Pose pose = poseStack.last();
            for (Quad quad : quads) {
                for (int i = 0; i < 4; i++) {
                    float[] p = quad.positions[i];
                    consumer.addVertex(pose, p[0], p[1], p[2])
                            .setColor(0xFFFFFFFF)
                            .setUv(quad.uvs[i][0], quad.uvs[i][1])
                            .setOverlay(overlay)
                            .setLight(light)
                            .setNormal(pose, quad.normal[0], quad.normal[1], quad.normal[2]);
                }
            }
            if (attachment != null) {
                attachment.accept(poseStack);
            }
            for (Bone child : children) {
                if (!(hasLook && child.ignoreParentLook)) {
                    child.render(poseStack, consumer, light, overlay);
                }
            }
            poseStack.popPose();
        }

        /** Pivot + décalage animé + rotation (repos + animation), ordre Blockbench Z * Y * X. */
        private void applyOwnTransform(PoseStack poseStack) {
            poseStack.translate(pivot[0] + offset[0], pivot[1] + offset[1], pivot[2] + offset[2]);
            if (poseRotation != null) {
                poseStack.mulPose(poseRotation);
            } else if (rotation[0] != 0 || rotation[1] != 0 || rotation[2] != 0) {
                poseStack.mulPose(new Quaternionf().rotationZYX(
                        (float) Math.toRadians(rotation[2]),
                        (float) Math.toRadians(rotation[1]),
                        (float) Math.toRadians(rotation[0])));
            }
            if (scale[0] != 1F || scale[1] != 1F || scale[2] != 1F) {
                poseStack.scale(scale[0], scale[1], scale[2]);
            }
            poseStack.translate(-pivot[0], -pivot[1], -pivot[2]);
        }
    }
}
