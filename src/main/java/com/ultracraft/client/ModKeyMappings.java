package com.ultracraft.client;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

/** Touches du mod (modifiables dans Options > Commandes). */
public final class ModKeyMappings {
    public static final String CATEGORY = "key.categories.ultracraft";

    /** Maintenir R : ouvre la roue des transformations. */
    public static final KeyMapping TRANSFORMATION_WHEEL = new KeyMapping(
            "key.ultracraft.transformation_wheel",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R,
            CATEGORY);

    /** Dash de V1 (Alt gauche par défaut). */
    public static final KeyMapping DASH = new KeyMapping(
            "key.ultracraft.dash",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_ALT,
            CATEGORY);

    private ModKeyMappings() {
    }
}
