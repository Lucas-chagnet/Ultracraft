package com.ultracraft.client.model;

import java.util.List;
import java.util.Map;

/**
 * Animation Blockbench (rotation / position / échelle par os, interpolation linéaire ou palier).
 * Les valeurs sont gardées telles que dans Blockbench ; la conversion de repère
 * (X et Y inversés pour la rotation, X inversé pour la position) se fait à l'application.
 */
public record BbAnimation(float length, boolean loop, Map<String, BoneTrack> tracks) {

    public record Keyframe(float time, float x, float y, float z, boolean step) {
    }

    public record BoneTrack(List<Keyframe> rotation, List<Keyframe> position, List<Keyframe> scale) {
    }

    /**
     * Applique l'animation au modèle.
     * @param seconds temps écoulé depuis le début
     * @param weight  intensité (1 = normale, 0 = aucun effet)
     */
    public void apply(BbModel model, float seconds, float weight) {
        apply(model, seconds, weight, null);
    }

    /** Comme {@link #apply(BbModel, float, float)} mais sans toucher à l'os {@code skipBone}. */
    public void apply(BbModel model, float seconds, float weight, String skipBone) {
        apply(model, seconds, weight, skipBone, false);
    }

    /**
     * Comme {@link #apply(BbModel, float, float)}, mais plus fluide : chaque passage d'une keyframe
     * à la suivante démarre et s'arrête en douceur au lieu d'aller à vitesse constante.
     */
    public void applySmooth(BbModel model, float seconds, float weight) {
        apply(model, seconds, weight, null, true);
    }

    private void apply(BbModel model, float seconds, float weight, String skipBone, boolean smooth) {
        if (weight <= 0) {
            return;
        }
        float t = seconds;
        if (loop && length > 0) {
            t = seconds % length;
        } else if (t > length) {
            t = length;
        }
        float[] value = new float[3];
        for (Map.Entry<String, BoneTrack> entry : tracks.entrySet()) {
            BbModel.Bone bone = model.bone(entry.getKey());
            if (bone == null || entry.getKey().equals(skipBone)) {
                continue;
            }
            BoneTrack track = entry.getValue();
            if (sample(track.rotation(), t, value, smooth)) {
                bone.rotation[0] -= value[0] * weight;
                bone.rotation[1] -= value[1] * weight;
                bone.rotation[2] += value[2] * weight;
            }
            if (sample(track.position(), t, value, smooth)) {
                bone.offset[0] -= value[0] * weight;
                bone.offset[1] += value[1] * weight;
                bone.offset[2] += value[2] * weight;
            }
            if (sample(track.scale(), t, value, smooth)) {
                // échelle autour du pivot de l'os (1 = taille normale)
                for (int i = 0; i < 3; i++) {
                    bone.scale[i] *= 1F + (value[i] - 1F) * weight;
                }
            }
        }
    }

    /**
     * Calcule la pose de l'animation sans l'appliquer : pour chaque os animé,
     * {rotX, rotY, rotZ, posX, posY, posZ} déjà convertis dans le repère du modèle.
     */
    public void pose(BbModel model, float seconds, String skipBone, Map<BbModel.Bone, float[]> out) {
        float t = seconds;
        if (loop && length > 0) {
            t = seconds % length;
        } else if (t > length) {
            t = length;
        }
        float[] value = new float[3];
        for (Map.Entry<String, BoneTrack> entry : tracks.entrySet()) {
            BbModel.Bone bone = model.bone(entry.getKey());
            if (bone == null || entry.getKey().equals(skipBone)) {
                continue;
            }
            float[] p = new float[6];
            BoneTrack track = entry.getValue();
            if (sample(track.rotation(), t, value)) {
                p[0] = -value[0];
                p[1] = -value[1];
                p[2] = value[2];
            }
            if (sample(track.position(), t, value)) {
                p[3] = -value[0];
                p[4] = value[1];
                p[5] = value[2];
            }
            out.put(bone, p);
        }
    }

    /**
     * Moment de cette animation dont la pose ressemble le plus à {@code other} au temps {@code otherTime}
     * (ex : l'image de la course où les bras sont le long du corps, comme en idle).
     */
    public float closestTimeTo(BbModel model, BbAnimation other, float otherTime, String skipBone) {
        Map<BbModel.Bone, float[]> target = new java.util.HashMap<>();
        if (other != null) {
            other.pose(model, otherTime, skipBone, target);
        }
        float[] zero = new float[6];
        float bestTime = 0;
        double bestDist = Double.MAX_VALUE;
        int steps = Math.max(1, (int) (length * 60));
        for (int i = 0; i < steps; i++) {
            float t = length * i / steps;
            Map<BbModel.Bone, float[]> pose = new java.util.HashMap<>();
            pose(model, t, skipBone, pose);
            double dist = 0;
            for (Map.Entry<BbModel.Bone, float[]> e : pose.entrySet()) {
                org.joml.Quaternionf a = e.getKey().eulerToQuat(e.getValue());
                org.joml.Quaternionf b = e.getKey().eulerToQuat(target.getOrDefault(e.getKey(), zero));
                dist += 2 * Math.acos(Math.min(1F, Math.abs(a.dot(b))));
            }
            if (dist < bestDist) {
                bestDist = dist;
                bestTime = t;
            }
        }
        return bestTime;
    }

    private static boolean sample(List<Keyframe> keys, float t, float[] out) {
        return sample(keys, t, out, false);
    }

    /** @param smooth vrai : départ et arrivée en douceur entre deux keyframes (courbe en S) */
    private static boolean sample(List<Keyframe> keys, float t, float[] out, boolean smooth) {
        if (keys.isEmpty()) {
            return false;
        }
        Keyframe before = keys.get(0);
        if (t <= before.time() || keys.size() == 1) {
            set(out, before);
            return true;
        }
        for (int i = 1; i < keys.size(); i++) {
            Keyframe after = keys.get(i);
            if (t <= after.time()) {
                if (before.step() || after.time() <= before.time()) {
                    set(out, before);
                } else {
                    float f = (t - before.time()) / (after.time() - before.time());
                    if (smooth) {
                        f = f * f * (3F - 2F * f);
                    }
                    out[0] = before.x() + (after.x() - before.x()) * f;
                    out[1] = before.y() + (after.y() - before.y()) * f;
                    out[2] = before.z() + (after.z() - before.z()) * f;
                }
                return true;
            }
            before = after;
        }
        set(out, before);
        return true;
    }

    private static void set(float[] out, Keyframe k) {
        out[0] = k.x();
        out[1] = k.y();
        out[2] = k.z();
    }
}
