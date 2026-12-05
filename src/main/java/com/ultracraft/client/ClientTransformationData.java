package com.ultracraft.client;

import java.util.HashMap;
import java.util.Map;

/** Copie côté client des transformations actives de chaque joueur visible (envoyée par le serveur). */
public final class ClientTransformationData {
    private static final Map<Integer, String> ACTIVE = new HashMap<>();

    private ClientTransformationData() {
    }

    /** Transformation active du joueur ayant cet id d'entité ("" = aucune). */
    public static String get(int entityId) {
        return ACTIVE.getOrDefault(entityId, "");
    }

    public static void set(int entityId, String id) {
        if (id == null || id.isEmpty()) {
            ACTIVE.remove(entityId);
        } else {
            ACTIVE.put(entityId, id);
        }
    }

    public static void clear() {
        ACTIVE.clear();
    }
}
