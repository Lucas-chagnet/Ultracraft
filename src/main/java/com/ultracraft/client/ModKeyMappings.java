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

    /** Glissade de V1, à maintenir (V par défaut : Ctrl et Maj sont déjà pris par le sprint et l'accroupi). */
    public static final KeyMapping SLIDE = new KeyMapping(
            "key.ultracraft.slide",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            CATEGORY);

    /** Coup de poing de V1 (G par défaut : F sert déjà à échanger les mains). */
    public static final KeyMapping PUNCH = new KeyMapping(
            "key.ultracraft.punch",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            CATEGORY);

    /** Monter sur la roquette la plus proche / en descendre (B par défaut). */
    public static final KeyMapping MOUNT_ROCKET = new KeyMapping(
            "key.ultracraft.mount_rocket",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            CATEGORY);

    /** Faire tirer l'Astrévore quand on le chevauche (N par défaut). */
    public static final KeyMapping DRAGON_SHOOT = new KeyMapping(
            "key.ultracraft.dragon_shoot",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_N,
            CATEGORY);

    private ModKeyMappings() {
    }
}
