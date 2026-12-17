package com.ultracraft.client;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.ultracraft.boss.Astrevore;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.VoxelShape;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.model.GeoModel;

/**
 * Pattes de l'Astrévore posées sur le terrain, et sa marche.
 * <p>
 * On part de la pose animée (idle...) : la position réelle de chaque pied est recalculée os par os, comme
 * GeckoLib le dessine. Le corps se penche selon la pente (avant/arrière, gauche/droite) et se place à la
 * bonne hauteur pour que les pieds touchent le sol ; puis chaque patte est pliée ou dépliée (cuisse + tibia)
 * pour que son pied arrive pile sur le sol sous lui. La marche déplace les pieds cibles : appui (le pied reste
 * planté au sol pendant que le corps avance) puis pas (il se lève et revient devant), en diagonale.
 */
final class AstrevoreLegs {
    /** Os de chaque patte, de la racine au pied : avant gauche, avant droite, arrière gauche, arrière droite. */
    private static final String[][] CHAINS = {
            { "root", "leg_fl_thigh", "leg_fl_shin", "leg_fl_foot" },
            { "root", "leg_fr_thigh", "leg_fr_shin", "leg_fr_foot" },
            { "root", "leg_hl_thigh", "leg_hl_shin", "leg_hl_mol", "leg_hl_foot" },
            { "root", "leg_hr_thigh", "leg_hr_shin", "leg_hr_mol", "leg_hr_foot" } };
    private static final String[] TAIL = { "tail_1", "tail_2", "tail_3", "tail_4", "tail_5", "tail_6" };
    /** Décalage de chaque patte dans le cycle de marche (marche à quatre pattes : AG, AvG, AD, AvD). */
    private static final float[] PHASE = { 0.25F, 0.75F, 0F, 0.5F };
    /** Distance parcourue (blocs) pendant un cycle de marche complet. */
    private static final float CYCLE = 2.4F;
    /** Part du cycle où le pied est au sol (le reste : il se lève et revient devant). */
    private static final float STANCE = 0.65F;
    /** Hauteur à laquelle le pied se lève (blocs, en jeu). */
    private static final float LIFT = 0.55F;
    private static final float MAX_PITCH = 30F;
    private static final float MAX_ROLL = 20F;
    private static final float MAX_OFFSET = 1.5F;
    /** Une patte avant peut descendre ou monter d'au plus ça (blocs du modèle) pour toucher le sol. */
    private static final float FRONT_REACH = 0.3F;
    /** Elle monte beaucoup moins (blocs du modèle) : sinon l'épaule sort du corps. */
    private static final float FRONT_RISE = 0.06F;
    /** Épaule de chaque patte avant baissée de ça (unités Blockbench) : la droite ressortait du corps. */
    private static final float[] SHOULDER_DROP = { 0F, 1.5F };

    private GeoBone[][] bones;
    /** Décalage ajouté à l'épaule de chaque patte avant à l'image précédente, et la valeur posée. */
    private final float[] lastAdded = new float[2];
    private final float[] lastPosY = { Float.NaN, Float.NaN };
    private final Vector3f[] sole = new Vector3f[4];
    private final GeoBone[] tail = new GeoBone[TAIL.length];

    private boolean resolve(GeoModel<Astrevore> model) {
        if (bones != null) {
            return true;
        }
        GeoBone[][] found = new GeoBone[4][];
        for (int leg = 0; leg < 4; leg++) {
            found[leg] = new GeoBone[CHAINS[leg].length];
            for (int k = 0; k < CHAINS[leg].length; k++) {
                found[leg][k] = model.getBone(CHAINS[leg][k]).orElse(null);
                if (found[leg][k] == null) {
                    return false;
                }
            }
            sole[leg] = soleOf(found[leg][found[leg].length - 1]);
        }
        for (int i = 0; i < TAIL.length; i++) {
            tail[i] = model.getBone(TAIL[i]).orElse(null);
        }
        bones = found;
        return true;
    }

    /** Dessous du pied (au repos) : le milieu de ses points les plus bas. */
    private static Vector3f soleOf(GeoBone foot) {
        float minY = Float.MAX_VALUE;
        for (GeoCube cube : foot.getCubes()) {
            for (GeoQuad quad : cube.quads()) {
                for (GeoVertex v : quad.vertices()) {
                    minY = Math.min(minY, v.position().y());
                }
            }
        }
        float x = 0, z = 0;
        int n = 0;
        for (GeoCube cube : foot.getCubes()) {
            for (GeoQuad quad : cube.quads()) {
                for (GeoVertex v : quad.vertices()) {
                    if (v.position().y() < minY + 0.05F) {
                        x += v.position().x();
                        z += v.position().z();
                        n++;
                    }
                }
            }
        }
        if (n == 0) {
            return new Vector3f(foot.getPivotX() / 16F, foot.getPivotY() / 16F, foot.getPivotZ() / 16F);
        }
        return new Vector3f(x / n, minY, z / n);
    }

    /**
     * Où est le pied (espace du modèle, en blocs avant agrandissement) avec la pose actuelle, en ajoutant a à
     * la cuisse et b au tibia (le pied, lui, garde son orientation).
     */
    private Vector3f foot(int leg, float a, float b) {
        Matrix4f m = new Matrix4f();
        GeoBone[] chain = bones[leg];
        Quaternionf[] rots = rotations(leg, a, b);
        for (int k = 0; k < chain.length; k++) {
            GeoBone bone = chain[k];
            m.translate(-bone.getPosX() / 16F, bone.getPosY() / 16F, bone.getPosZ() / 16F);
            m.translate(bone.getPivotX() / 16F, bone.getPivotY() / 16F, bone.getPivotZ() / 16F);
            m.rotate(rots[k]);
            m.scale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ());
            m.translate(-bone.getPivotX() / 16F, -bone.getPivotY() / 16F, -bone.getPivotZ() / 16F);
        }
        return m.transformPosition(new Vector3f(sole[leg]));
    }

    /**
     * Rotation de chaque os de la patte avec la correction (a cuisse, b tibia, le pied compense).
     * Pattes arrière : ajoutée à la rotation X de l'os. Pattes avant : leur pose animée est très tordue
     * (tibia tourné sur les 3 axes), donc la correction tourne autour de l'axe gauche-droite du corps,
     * pour que la patte se plie bien d'avant en arrière, dans le plan du corps.
     */
    private Quaternionf[] rotations(int leg, float a, float b) {
        GeoBone[] chain = bones[leg];
        boolean front = leg < 2;
        Quaternionf parent = new Quaternionf();
        Quaternionf[] out = new Quaternionf[chain.length];
        for (int k = 0; k < chain.length; k++) {
            GeoBone bone = chain[k];
            float extra = k == 1 ? a : k == 2 ? b : k == 3 ? -(a + b) : 0F;
            Quaternionf r;
            if (front && extra != 0F) {
                Vector3f axis = parent.conjugate(new Quaternionf()).transform(new Vector3f(1F, 0F, 0F));
                r = new Quaternionf().rotationAxis(extra, axis.x, axis.y, axis.z)
                        .mul(new Quaternionf().rotationZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX()));
            } else {
                r = new Quaternionf().rotationZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX() + extra);
            }
            out[k] = r;
            parent.mul(r);
        }
        return out;
    }

    /** Plie la cuisse et le tibia pour amener le pied sur la cible (moindres carrés, quelques itérations). */
    private void reach(int leg, Vector3f target) {
        float a = 0F, b = 0F;
        final float h = 0.01F, side = 0.3F; // l'écart sur le côté compte moins
        for (int iter = 0; iter < 6; iter++) {
            Vector3f p = foot(leg, a, b);
            float rx = (p.x - target.x) * side, ry = p.y - target.y, rz = p.z - target.z;
            if (rx * rx + ry * ry + rz * rz < 1e-6F) {
                break;
            }
            Vector3f pa = foot(leg, a + h, b), pb = foot(leg, a, b + h);
            float ax = (pa.x - p.x) / h * side, ay = (pa.y - p.y) / h, az = (pa.z - p.z) / h;
            float bx = (pb.x - p.x) / h * side, by = (pb.y - p.y) / h, bz = (pb.z - p.z) / h;
            float lambda = 0.002F;
            float aa = ax * ax + ay * ay + az * az + lambda, ab = ax * bx + ay * by + az * bz;
            float bb = bx * bx + by * by + bz * bz + lambda;
            float ar = ax * rx + ay * ry + az * rz, br = bx * rx + by * ry + bz * rz;
            float det = aa * bb - ab * ab;
            if (Math.abs(det) < 1e-9F) {
                break;
            }
            float da = -(bb * ar - ab * br) / det, db = -(aa * br - ab * ar) / det;
            a = Mth.clamp(a + Mth.clamp(da, -0.4F, 0.4F), -1.6F, 1.6F);
            b = Mth.clamp(b + Mth.clamp(db, -0.4F, 0.4F), -1.6F, 1.6F);
        }
        GeoBone[] chain = bones[leg];
        if (leg >= 2) {
            chain[1].setRotX(chain[1].getRotX() + a);
            chain[2].setRotX(chain[2].getRotX() + b);
            chain[3].setRotX(chain[3].getRotX() - (a + b));
            return;
        }
        Quaternionf[] rots = rotations(leg, a, b);
        for (int k = 1; k <= 3; k++) {
            Vector3f e = rots[k].getEulerAnglesZYX(new Vector3f());
            chain[k].setRotX(e.x);
            chain[k].setRotY(e.y);
            chain[k].setRotZ(e.z);
        }
    }

    // ------------------------------------------------------------------ corps : pente et hauteur (rendu)

    /**
     * Inclinaison et hauteur du corps selon le terrain sous ses 4 pattes (lissées). Appelé par le rendu avant
     * de dessiner ; il applique ensuite fitOffset / fitPitch / fitRoll.
     */
    static void fitBody(Astrevore dragon, float partialTick) {
        float s = Astrevore.MODEL_SCALE;
        boolean onGround = !dragon.isFlying();
        dragon.groundBlend += ((onGround ? 1F : 0F) - dragon.groundBlend) * 0.15F;
        float[][] sn = dragon.soleNeutral;
        float[] g = new float[4];
        double y = Mth.lerp(partialTick, dragon.yo, dragon.getY());
        for (int i = 0; i < 4; i++) {
            g[i] = (float) (groundAt(dragon, partialTick, sn[i][0], sn[i][1]) - y);
        }
        float zFront = (sn[0][1] + sn[1][1]) / 2, zHind = (sn[2][1] + sn[3][1]) / 2;
        float xLeft = (sn[0][0] + sn[2][0]) / 2, xRight = (sn[1][0] + sn[3][0]) / 2;
        dragon.zMid = (zFront + zHind) / 2;
        float pitch = 0F, roll = 0F, offset = 0F;
        if (onGround) {
            pitch = Mth.clamp((float) Math.toDegrees(Math.atan2((g[2] + g[3]) / 2 - (g[0] + g[1]) / 2, (zFront - zHind) * s)),
                    -MAX_PITCH, MAX_PITCH);
            roll = Mth.clamp((float) Math.toDegrees(Math.atan2((g[0] + g[2]) / 2 - (g[1] + g[3]) / 2, (xLeft - xRight) * s)),
                    -MAX_ROLL, MAX_ROLL);
            float sum = 0F;
            for (int i = 0; i < 4; i++) {
                sum += g[i] - tilt(pitch, roll, dragon.zMid, sn[i][0], sn[i][1]);
            }
            // les pieds animés sont à soleAvgY (souvent sous le sol du modèle) : le corps monte d'autant
            offset = Mth.clamp(sum / 4 - dragon.soleAvgY * s, -MAX_OFFSET, MAX_OFFSET);
        }
        dragon.fitPitch += (pitch - dragon.fitPitch) * 0.2F;
        dragon.fitRoll += (roll - dragon.fitRoll) * 0.2F;
        dragon.fitOffset += (offset - dragon.fitOffset) * 0.2F;
    }

    /** De combien (blocs) le corps penché déplace un point du modèle (x, z en blocs du modèle) vers le haut. */
    private static float tilt(float pitch, float roll, float zMid, float mx, float mz) {
        float s = Astrevore.MODEL_SCALE;
        return -Mth.sin(pitch * Mth.DEG_TO_RAD) * (mz - zMid) * s + Mth.sin(roll * Mth.DEG_TO_RAD) * mx * s;
    }

    /** Hauteur du sol sous un point du modèle (x : gauche, z : avant, en blocs du modèle). */
    private static double groundAt(Astrevore dragon, float partialTick, float mx, float mz) {
        float s = Astrevore.MODEL_SCALE;
        float yaw = Mth.rotLerp(partialTick, dragon.yBodyRotO, dragon.yBodyRot) * Mth.DEG_TO_RAD;
        double x = Mth.lerp(partialTick, dragon.xo, dragon.getX()) + (Mth.cos(yaw) * mx - Mth.sin(yaw) * mz) * s;
        double z = Mth.lerp(partialTick, dragon.zo, dragon.getZ()) + (Mth.sin(yaw) * mx + Mth.cos(yaw) * mz) * s;
        double y = Mth.lerp(partialTick, dragon.yo, dragon.getY());
        return groundHeight(dragon.level(), x, y, z);
    }

    /** Haut du sol solide sous un point (cherche au-dessus et en dessous). */
    private static double groundHeight(Level level, double x, double y, double z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int by = Mth.floor(y + 3.2); by >= Mth.floor(y - 4); by--) {
            pos.set(Mth.floor(x), by, Mth.floor(z));
            VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (!shape.isEmpty()) {
                return by + shape.max(Direction.Axis.Y);
            }
        }
        return y - 4;
    }

    // ------------------------------------------------------------------ pattes (après l'animation)

    /** Pose les pattes (et la marche) sur la pose animée. */
    void apply(GeoModel<Astrevore> model, Astrevore dragon, float partialTick) {
        if (!resolve(model)) {
            return;
        }
        float s = Astrevore.MODEL_SCALE;
        float blend = dragon.groundBlend;
        float walk = Mth.lerp(partialTick, dragon.walkAmountO, dragon.walkAmount) * blend;
        float dist = Mth.lerp(partialTick, dragon.walkDistO, dragon.walkDist);
        float stride = STANCE * CYCLE / s; // le pied reste planté : il recule d'autant que le corps avance
        float lift = LIFT / s;
        double y = Mth.lerp(partialTick, dragon.yo, dragon.getY());
        float soleSum = 0F, weightSum = 0F;
        // si l'animation ne bouge pas l'épaule, GeckoLib garde notre décalage de l'image d'avant : on l'enlève
        for (int leg = 0; leg < 2; leg++) {
            GeoBone thigh = bones[leg][1];
            if (Math.abs(thigh.getPosY() - lastPosY[leg]) < 1e-4F) {
                thigh.setPosY(thigh.getPosY() - lastAdded[leg]);
            }
            lastPosY[leg] = Float.NaN;
        }
        for (int leg = 0; leg < 4; leg++) {
            Vector3f rest = foot(leg, 0F, 0F);
            dragon.soleNeutral[leg][0] = rest.x;
            dragon.soleNeutral[leg][1] = rest.z;
            float u = frac(dist / CYCLE + PHASE[leg]);
            boolean swing = u >= STANCE;
            float dz, up;
            if (!swing) {
                dz = Mth.lerp(u / STANCE, stride / 2, -stride / 2);
                up = 0F;
            } else {
                float w = (u - STANCE) / (1F - STANCE);
                dz = Mth.lerp(w * w * (3F - 2F * w), -stride / 2, stride / 2);
                up = Mth.sin(Mth.PI * w) * lift;
            }
            dz *= walk;
            up *= walk;
            // la hauteur du corps est réglée par les pattes arrière (les avant s'adaptent ensuite)
            float weight = leg < 2 ? 0F : 1F - (swing ? walk : 0F);
            soleSum += rest.y * weight;
            weightSum += weight;
            if (blend < 0.01F || skip(dragon, leg)) {
                continue;
            }
            if (leg < 2) {
                frontLeg(dragon, leg, rest, u, walk, blend, partialTick, y);
                continue;
            }
            float tz = rest.z + dz;
            float ground = (float) (groundAt(dragon, partialTick, rest.x, tz) - y);
            float gy = (ground - dragon.fitOffset - tilt(dragon.fitPitch, dragon.fitRoll, dragon.zMid, rest.x, tz)) / s;
            reach(leg, new Vector3f(rest.x, Mth.lerp(blend, rest.y, gy + up), Mth.lerp(blend, rest.z, tz)));
        }
        dragon.soleAvgY = weightSum > 0F ? soleSum / weightSum : 0F;
        // la queue ondule en marchant
        float sway = Mth.sin(dist / CYCLE * Mth.TWO_PI) * 0.07F * walk;
        for (int i = 0; i < tail.length; i++) {
            GeoBone bone = tail[i];
            if (bone != null) {
                bone.setRotY(bone.getRotY() + sway * (i + 1) / tail.length * 1.5F);
            }
        }
    }

    /**
     * Patte avant : on garde la forme de l'animation. En marchant, toute la patte pivote d'avant en arrière
     * depuis l'épaule (autour de l'axe gauche-droite du corps, le pied reste à plat) ; puis elle descend ou
     * monte d'un bloc pour que le pied se pose sur le sol (et se lève pendant le pas).
     */
    private void frontLeg(Astrevore dragon, int leg, Vector3f rest, float u, float walk, float blend, float partialTick,
                          double y) {
        float s = Astrevore.MODEL_SCALE;
        GeoBone thigh = bones[leg][1];
        float hipY = thigh.getPivotY() / 16F, hipZ = thigh.getPivotZ() / 16F;
        float length = Math.max(0.3F, (float) Math.sqrt((rest.y - hipY) * (rest.y - hipY) + (rest.z - hipZ) * (rest.z - hipZ)));
        float stride = STANCE * CYCLE / s;
        float amp = (float) Math.asin(Math.min(0.9F, stride / 2 / length));
        float angle, up;
        if (u < STANCE) {
            angle = Mth.lerp(u / STANCE, -amp, amp); // appui : le pied recule sous le corps qui avance
            up = 0F;
        } else {
            float w = (u - STANCE) / (1F - STANCE);
            angle = Mth.lerp(w * w * (3F - 2F * w), amp, -amp); // pas : la patte revient devant
            up = Mth.sin(Mth.PI * w) * LIFT / s;
        }
        angle *= walk;
        up *= walk;
        Vector3f p = foot(leg, angle, 0F);
        float ground = (float) (groundAt(dragon, partialTick, p.x, p.z) - y);
        float gy = (ground - dragon.fitOffset - tilt(dragon.fitPitch, dragon.fitRoll, dragon.zMid, p.x, p.z)) / s;
        float dy = Mth.clamp(gy + up - p.y, -FRONT_REACH, FRONT_RISE) * blend;
        Quaternionf[] rots = rotations(leg, angle, 0F);
        for (int k = 1; k <= 3; k += 2) { // cuisse, et pied qui compense pour rester à plat
            Vector3f e = rots[k].getEulerAnglesZYX(new Vector3f());
            bones[leg][k].setRotX(e.x);
            bones[leg][k].setRotY(e.y);
            bones[leg][k].setRotZ(e.z);
        }
        // si l'animation ne bouge pas cet os, GeckoLib garde notre valeur d'une image à l'autre : on repart de la base
        lastAdded[leg] = dy * 16F - SHOULDER_DROP[leg];
        lastPosY[leg] = thigh.getPosY() + lastAdded[leg];
        thigh.setPosY(lastPosY[leg]);
    }

    /** Patte qui attaque : on la laisse à son geste. */
    private static boolean skip(Astrevore dragon, int leg) {
        int state = dragon.getState();
        if (state == Astrevore.STATE_STOMP) {
            return leg < 2;
        }
        return state == Astrevore.STATE_CLAW && leg == (dragon.isClawLeft() ? 0 : 1);
    }

    private static float frac(float v) {
        return v - Mth.floor(v);
    }
}
