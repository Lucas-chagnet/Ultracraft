package com.monmod.client;

/** Copie côté client de la transformation active (envoyée par le serveur). */
public final class ClientTransformationData {
    private static String active = "";

    private ClientTransformationData() {
    }

    public static String getActive() {
        return active;
    }

    public static void setActive(String id) {
        active = id == null ? "" : id;
    }
}
