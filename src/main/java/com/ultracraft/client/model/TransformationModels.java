package com.ultracraft.client.model;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ultracraft.Ultracraft;
import com.ultracraft.transformation.Transformation;
import com.ultracraft.transformation.Transformations;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/** Charge les modèles .bbmodel des transformations (et les recharge avec F3+T). */
public final class TransformationModels extends SimplePreparableReloadListener<Map<String, JsonObject>> {
    private static final Map<String, BbModel> MODELS = new HashMap<>();
    /** Modèles des armes (fichiers à part, accrochés à la main). */
    private static final Map<String, BbModel> WEAPONS = new HashMap<>();
    /** Armes à charger depuis weapons/<nom>.bbmodel. */
    private static final String[] WEAPON_NAMES = { "revolver", "marksman", "slamrevolver", "piece", "rocketlauncher", "rocketlauncher_green", "rocketlauncher_red", "rocket", "cannonball", "astrevore_claws" };
    private static final String WEAPON_PREFIX = "weapon:";

    public static BbModel get(String transformationId) {
        return MODELS.get(transformationId);
    }

    /** Modèle d'une arme (ex : "revolver"), ou null s'il manque. */
    public static BbModel weapon(String name) {
        return WEAPONS.get(name);
    }

    @Override
    protected Map<String, JsonObject> prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<String, JsonObject> files = new HashMap<>();
        for (Transformation t : Transformations.all()) {
            ResourceLocation path = ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "transformations/" + t.id() + ".bbmodel");
            Optional<Resource> resource = resourceManager.getResource(path);
            if (resource.isEmpty()) {
                Ultracraft.LOGGER.warn("Pas de modèle pour la transformation {} ({})", t.id(), path);
                continue;
            }
            try (Reader reader = resource.get().openAsReader()) {
                files.put(t.id(), JsonParser.parseReader(reader).getAsJsonObject());
            } catch (Exception e) {
                Ultracraft.LOGGER.error("Impossible de lire {}", path, e);
            }
        }
        for (String name : WEAPON_NAMES) {
            ResourceLocation path = ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "weapons/" + name + ".bbmodel");
            Optional<Resource> resource = resourceManager.getResource(path);
            if (resource.isEmpty()) {
                Ultracraft.LOGGER.warn("Pas de modèle pour l'arme {} ({})", name, path);
                continue;
            }
            try (Reader reader = resource.get().openAsReader()) {
                files.put(WEAPON_PREFIX + name, JsonParser.parseReader(reader).getAsJsonObject());
            } catch (Exception e) {
                Ultracraft.LOGGER.error("Impossible de lire {}", path, e);
            }
        }
        return files;
    }

    @Override
    protected void apply(Map<String, JsonObject> files, ResourceManager resourceManager, ProfilerFiller profiler) {
        MODELS.clear();
        WEAPONS.clear();
        files.forEach((id, json) -> {
            if (id.startsWith(WEAPON_PREFIX)) {
                String name = id.substring(WEAPON_PREFIX.length());
                try {
                    WEAPONS.put(name, BbModelLoader.load(json,
                            ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "weapon_texture/" + name),
                            ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "textures/weapon/" + name + ".png")));
                } catch (Exception e) {
                    Ultracraft.LOGGER.error("Modèle invalide pour l'arme {}", name, e);
                }
                return;
            }
            try {
                ResourceLocation tex = ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "transformation_texture/" + id);
                ResourceLocation fallback = ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "textures/transformation/" + id + ".png");
                MODELS.put(id, BbModelLoader.load(json, tex, fallback));
            } catch (Exception e) {
                Ultracraft.LOGGER.error("Modèle invalide pour la transformation {}", id, e);
            }
        });
        Ultracraft.LOGGER.info("{} modèle(s) de transformation et {} arme(s) chargé(s)", MODELS.size(), WEAPONS.size());
    }
}
