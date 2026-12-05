package com.monmod.client.model;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.monmod.MonMod;
import com.monmod.transformation.Transformation;
import com.monmod.transformation.Transformations;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/** Charge les modèles .bbmodel des transformations (et les recharge avec F3+T). */
public final class TransformationModels extends SimplePreparableReloadListener<Map<String, JsonObject>> {
    private static final Map<String, BbModel> MODELS = new HashMap<>();

    public static BbModel get(String transformationId) {
        return MODELS.get(transformationId);
    }

    @Override
    protected Map<String, JsonObject> prepare(ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<String, JsonObject> files = new HashMap<>();
        for (Transformation t : Transformations.all()) {
            ResourceLocation path = ResourceLocation.fromNamespaceAndPath(MonMod.MODID, "transformations/" + t.id() + ".bbmodel");
            Optional<Resource> resource = resourceManager.getResource(path);
            if (resource.isEmpty()) {
                MonMod.LOGGER.warn("Pas de modèle pour la transformation {} ({})", t.id(), path);
                continue;
            }
            try (Reader reader = resource.get().openAsReader()) {
                files.put(t.id(), JsonParser.parseReader(reader).getAsJsonObject());
            } catch (Exception e) {
                MonMod.LOGGER.error("Impossible de lire {}", path, e);
            }
        }
        return files;
    }

    @Override
    protected void apply(Map<String, JsonObject> files, ResourceManager resourceManager, ProfilerFiller profiler) {
        MODELS.clear();
        files.forEach((id, json) -> {
            try {
                ResourceLocation tex = ResourceLocation.fromNamespaceAndPath(MonMod.MODID, "transformation_texture/" + id);
                ResourceLocation fallback = ResourceLocation.fromNamespaceAndPath(MonMod.MODID, "textures/transformation/" + id + ".png");
                MODELS.put(id, BbModelLoader.load(json, tex, fallback));
            } catch (Exception e) {
                MonMod.LOGGER.error("Modèle invalide pour la transformation {}", id, e);
            }
        });
        MonMod.LOGGER.info("{} modèle(s) de transformation chargé(s)", MODELS.size());
    }
}
