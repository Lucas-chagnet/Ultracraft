package com.ultracraft.client;

import java.util.HashMap;
import java.util.Map;

import com.ultracraft.Ultracraft;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Parry réussi : animation du joueur qui a paré, et pour soi un flash blanc et un tremblement d'écran.
 */
@EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
public final class ParryEffects {
    /** Durée du flash blanc (millisecondes) et son opacité au départ (0 à 1). */
    private static final long FLASH_MS = 250;
    private static final float FLASH_ALPHA = 0.7F;
    /** Durée et force (degrés) du tremblement d'écran. */
    private static final long SHAKE_MS = 350;
    private static final float SHAKE_DEGREES = 2.5F;

    /** Tick du dernier parry de chaque joueur (pour l'animation). */
    private static final Map<Integer, Integer> PARRY_START = new HashMap<>();
    /** Moment du dernier parry du joueur local (millisecondes), ou -1. */
    private static long localParryMs = -1;

    private ParryEffects() {
    }

    /** Le serveur annonce un parry. */
    public static void onParry(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        if (mc.level.getEntity(entityId) instanceof Player player) {
            PARRY_START.put(entityId, player.tickCount);
        }
        if (mc.player != null && mc.player.getId() == entityId) {
            localParryMs = Util.getMillis();
        }
    }

    /** Tick du début du dernier parry de ce joueur, ou null. */
    public static Integer parryStartTick(Player player) {
        Integer start = PARRY_START.get(player.getId());
        if (start != null && start > player.tickCount) {
            PARRY_START.remove(player.getId()); // le joueur a été recréé (respawn, changement de monde)
            return null;
        }
        return start;
    }

    /** Progression 0 -> 1 d'un effet local, ou -1 s'il est fini. */
    private static float progress(long duration) {
        if (localParryMs < 0) {
            return -1F;
        }
        float t = (Util.getMillis() - localParryMs) / (float) duration;
        return t >= 1F ? -1F : t;
    }

    @SubscribeEvent
    static void onRenderGui(RenderGuiEvent.Post event) {
        float t = progress(FLASH_MS);
        if (t < 0F) {
            return;
        }
        float fade = 1F - t;
        int alpha = (int) (FLASH_ALPHA * fade * fade * 255F);
        if (alpha <= 0) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), (alpha << 24) | 0xFFFFFF);
    }

    @SubscribeEvent
    static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        float t = progress(SHAKE_MS);
        if (t < 0F) {
            return;
        }
        float strength = SHAKE_DEGREES * (1F - t) * (1F - t);
        // secousses rapides, différentes sur chaque axe
        float time = (Util.getMillis() - localParryMs) / 1000F;
        event.setYaw(event.getYaw() + strength * Mth.sin(time * 71F));
        event.setPitch(event.getPitch() + strength * Mth.sin(time * 89F + 1.3F));
        event.setRoll(event.getRoll() + strength * Mth.sin(time * 53F + 2.1F));
    }
}
