package com.ultracraft.client.model;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.joml.Matrix3f;
import org.joml.Vector3f;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Lit un fichier .bbmodel (format Blockbench « Modded Entity » ou « Generic »). */
public final class BbModelLoader {
    private BbModelLoader() {
    }

    /**
     * @param json        contenu du .bbmodel
     * @param textureId   identifiant sous lequel enregistrer la texture intégrée
     * @param fallbackTex texture à utiliser si le .bbmodel n'en contient pas
     */
    public static BbModel load(JsonObject json, ResourceLocation textureId, ResourceLocation fallbackTex) throws IOException {
        float texW = 16, texH = 16;
        if (json.has("resolution")) {
            JsonObject res = json.getAsJsonObject("resolution");
            texW = res.get("width").getAsFloat();
            texH = res.get("height").getAsFloat();
        }

        ResourceLocation texture = fallbackTex;
        JsonArray textures = json.has("textures") ? json.getAsJsonArray("textures") : new JsonArray();
        if (!textures.isEmpty()) {
            // la texture utilisée par le plus de faces (un fichier peut en garder d'anciennes inutilisées)
            Map<Integer, Integer> uses = new HashMap<>();
            if (json.has("elements")) {
                for (JsonElement el : json.getAsJsonArray("elements")) {
                    JsonObject faces = el.getAsJsonObject().getAsJsonObject("faces");
                    if (faces == null) {
                        continue;
                    }
                    for (Map.Entry<String, JsonElement> face : faces.entrySet()) {
                        JsonObject f = face.getValue().getAsJsonObject();
                        if (f.has("texture") && f.get("texture").isJsonPrimitive()
                                && f.get("texture").getAsJsonPrimitive().isNumber()) {
                            uses.merge(f.get("texture").getAsInt(), 1, Integer::sum);
                        }
                    }
                }
            }
            int index = uses.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(0);
            if (index < 0 || index >= textures.size()) {
                index = 0;
            }
            JsonObject tex = textures.get(index).getAsJsonObject();
            if (tex.has("uv_width")) {
                texW = tex.get("uv_width").getAsFloat();
                texH = tex.get("uv_height").getAsFloat();
            }
            String source = tex.has("source") ? tex.get("source").getAsString() : "";
            int comma = source.indexOf(',');
            if (source.startsWith("data:image/png;base64,") && comma > 0) {
                byte[] png = Base64.getDecoder().decode(source.substring(comma + 1));
                NativeImage image = NativeImage.read(new ByteArrayInputStream(png));
                Minecraft.getInstance().getTextureManager().register(textureId, new DynamicTexture(image));
                texture = textureId;
            }
        }

        // Cubes par uuid
        Map<String, JsonObject> elements = new HashMap<>();
        for (JsonElement e : json.getAsJsonArray("elements")) {
            JsonObject o = e.getAsJsonObject();
            elements.put(o.get("uuid").getAsString(), o);
        }

        // Blockbench 5 : les groupes (nom, pivot, rotation) sont rangés à part, l'arbre ne garde que leur uuid
        Map<String, JsonObject> groups = new HashMap<>();
        if (json.has("groups")) {
            for (JsonElement g : json.getAsJsonArray("groups")) {
                JsonObject o = g.getAsJsonObject();
                if (o.has("uuid")) {
                    groups.put(o.get("uuid").getAsString(), o);
                }
            }
        }

        List<BbModel.Bone> roots = new ArrayList<>();
        List<BbModel.Quad> looseQuads = new ArrayList<>();
        for (JsonElement node : json.getAsJsonArray("outliner")) {
            if (node.isJsonPrimitive()) {
                addCube(elements.get(node.getAsString()), looseQuads, texW, texH);
            } else {
                roots.add(readBone(node.getAsJsonObject(), groups, elements, texW, texH));
            }
        }
        if (!looseQuads.isEmpty()) {
            roots.add(new BbModel.Bone("__root", new float[3], new float[3], looseQuads, List.of()));
        }

        Map<String, BbAnimation> animations = new HashMap<>();
        if (json.has("animations")) {
            for (JsonElement a : json.getAsJsonArray("animations")) {
                JsonObject anim = a.getAsJsonObject();
                animations.put(anim.get("name").getAsString(), readAnimation(anim));
            }
        }
        return new BbModel(roots, animations, texture);
    }

    private static BbModel.Bone readBone(JsonObject node, Map<String, JsonObject> groups, Map<String, JsonObject> elements,
                                         float texW, float texH) {
        List<BbModel.Quad> quads = new ArrayList<>();
        List<BbModel.Bone> children = new ArrayList<>();
        for (JsonElement child : node.getAsJsonArray("children")) {
            if (child.isJsonPrimitive()) {
                addCube(elements.get(child.getAsString()), quads, texW, texH);
            } else {
                children.add(readBone(child.getAsJsonObject(), groups, elements, texW, texH));
            }
        }
        JsonObject group = node;
        if (!node.has("name") && node.has("uuid")) {
            group = groups.getOrDefault(node.get("uuid").getAsString(), node);
        }
        return new BbModel.Bone(group.has("name") ? group.get("name").getAsString() : "",
                vec(group, "origin"), vec(group, "rotation"), quads, children);
    }

    private static void addCube(JsonObject cube, List<BbModel.Quad> out, float texW, float texH) {
        if (cube == null || (cube.has("visibility") && !cube.get("visibility").getAsBoolean())
                || (cube.has("export") && !cube.get("export").getAsBoolean())) {
            return;
        }
        float inflate = cube.has("inflate") && !cube.get("inflate").isJsonNull() ? cube.get("inflate").getAsFloat() : 0;
        float[] from = vec(cube, "from");
        float[] to = vec(cube, "to");
        float x0 = from[0] - inflate, y0 = from[1] - inflate, z0 = from[2] - inflate;
        float x1 = to[0] + inflate, y1 = to[1] + inflate, z1 = to[2] + inflate;

        // Rotation du cube autour de son origine (ordre Blockbench : Z * Y * X)
        float[] origin = vec(cube, "origin");
        float[] rot = vec(cube, "rotation");
        Matrix3f matrix = new Matrix3f().rotationZYX(
                (float) Math.toRadians(rot[2]), (float) Math.toRadians(rot[1]), (float) Math.toRadians(rot[0]));

        JsonObject faces = cube.getAsJsonObject("faces");
        for (String dir : faces.keySet()) {
            JsonObject face = faces.getAsJsonObject(dir);
            if (!face.has("uv") || !face.has("texture") || face.get("texture").isJsonNull()
                    || (face.get("texture").isJsonPrimitive() && face.get("texture").getAsJsonPrimitive().isBoolean())) {
                continue;
            }
            // Sommets dans l'ordre : haut-gauche, bas-gauche, bas-droite, haut-droite (convention Minecraft/Blockbench)
            float[][] corners;
            float[] normal;
            switch (dir) {
                case "north" -> {
                    corners = new float[][] { { x1, y1, z0 }, { x1, y0, z0 }, { x0, y0, z0 }, { x0, y1, z0 } };
                    normal = new float[] { 0, 0, -1 };
                }
                case "south" -> {
                    corners = new float[][] { { x0, y1, z1 }, { x0, y0, z1 }, { x1, y0, z1 }, { x1, y1, z1 } };
                    normal = new float[] { 0, 0, 1 };
                }
                case "west" -> {
                    corners = new float[][] { { x0, y1, z0 }, { x0, y0, z0 }, { x0, y0, z1 }, { x0, y1, z1 } };
                    normal = new float[] { -1, 0, 0 };
                }
                case "east" -> {
                    corners = new float[][] { { x1, y1, z1 }, { x1, y0, z1 }, { x1, y0, z0 }, { x1, y1, z0 } };
                    normal = new float[] { 1, 0, 0 };
                }
                case "up" -> {
                    corners = new float[][] { { x0, y1, z0 }, { x0, y1, z1 }, { x1, y1, z1 }, { x1, y1, z0 } };
                    normal = new float[] { 0, 1, 0 };
                }
                case "down" -> {
                    corners = new float[][] { { x0, y0, z1 }, { x0, y0, z0 }, { x1, y0, z0 }, { x1, y0, z1 } };
                    normal = new float[] { 0, -1, 0 };
                }
                default -> {
                    continue;
                }
            }
            JsonArray uv = face.getAsJsonArray("uv");
            float u1 = uv.get(0).getAsFloat() / texW, v1 = uv.get(1).getAsFloat() / texH;
            float u2 = uv.get(2).getAsFloat() / texW, v2 = uv.get(3).getAsFloat() / texH;
            float[][] uvs = { { u1, v1 }, { u1, v2 }, { u2, v2 }, { u2, v1 } };
            int faceRotation = face.has("rotation") ? face.get("rotation").getAsInt() : 0;
            for (int r = 0; r < (faceRotation / 90) % 4; r++) {
                uvs = new float[][] { uvs[1], uvs[2], uvs[3], uvs[0] };
            }

            for (float[] c : corners) {
                Vector3f p = new Vector3f(c[0] - origin[0], c[1] - origin[1], c[2] - origin[2]).mul(matrix);
                c[0] = p.x + origin[0];
                c[1] = p.y + origin[1];
                c[2] = p.z + origin[2];
            }
            Vector3f n = new Vector3f(normal[0], normal[1], normal[2]).mul(matrix);
            out.add(new BbModel.Quad(corners, uvs, new float[] { n.x, n.y, n.z }));
        }
    }

    private static BbAnimation readAnimation(JsonObject anim) {
        float length = anim.has("length") ? anim.get("length").getAsFloat() : 0;
        boolean loop = anim.has("loop") && "loop".equals(anim.get("loop").getAsString());
        Map<String, BbAnimation.BoneTrack> tracks = new HashMap<>();
        if (anim.has("animators")) {
            JsonObject animators = anim.getAsJsonObject("animators");
            for (String key : animators.keySet()) {
                JsonObject animator = animators.getAsJsonObject(key);
                if (!animator.has("name") || !animator.has("keyframes")) {
                    continue;
                }
                List<BbAnimation.Keyframe> rotation = new ArrayList<>();
                List<BbAnimation.Keyframe> position = new ArrayList<>();
                List<BbAnimation.Keyframe> scale = new ArrayList<>();
                for (JsonElement k : animator.getAsJsonArray("keyframes")) {
                    JsonObject kf = k.getAsJsonObject();
                    String channel = kf.get("channel").getAsString();
                    JsonObject dp = kf.getAsJsonArray("data_points").get(0).getAsJsonObject();
                    boolean step = kf.has("interpolation") && "step".equals(kf.get("interpolation").getAsString());
                    BbAnimation.Keyframe keyframe = new BbAnimation.Keyframe(kf.get("time").getAsFloat(),
                            num(dp, "x"), num(dp, "y"), num(dp, "z"), step);
                    if (channel.equals("rotation")) {
                        rotation.add(keyframe);
                    } else if (channel.equals("position")) {
                        position.add(keyframe);
                    } else if (channel.equals("scale")) {
                        scale.add(keyframe);
                    }
                }
                rotation.sort(Comparator.comparingDouble(BbAnimation.Keyframe::time));
                position.sort(Comparator.comparingDouble(BbAnimation.Keyframe::time));
                scale.sort(Comparator.comparingDouble(BbAnimation.Keyframe::time));
                tracks.put(animator.get("name").getAsString(), new BbAnimation.BoneTrack(rotation, position, scale));
            }
        }
        return new BbAnimation(length, loop, tracks);
    }

    /** Valeur de keyframe (nombre ou texte ; les expressions Molang ne sont pas gérées → 0). */
    private static float num(JsonObject o, String key) {
        if (!o.has(key)) {
            return 0;
        }
        try {
            return Float.parseFloat(o.get(key).getAsString().trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static float[] vec(JsonObject o, String key) {
        float[] v = new float[3];
        if (o.has(key) && o.get(key).isJsonArray()) {
            JsonArray a = o.getAsJsonArray(key);
            for (int i = 0; i < 3 && i < a.size(); i++) {
                v[i] = a.get(i).getAsFloat();
            }
        }
        return v;
    }
}
