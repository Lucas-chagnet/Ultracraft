package com.ultracraft.client;

import com.ultracraft.Ultracraft;
import com.ultracraft.movement.V1Movement;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * HUD de V1 : un panneau en bas à gauche avec la vie et l'endurance,
 * qui remplace les cœurs et l'armure vanilla pendant la transformation.
 */
@EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
public final class V1Hud {
    private static final int PANEL_WIDTH = 124;
    private static final int PANEL_HEIGHT = 34;
    private static final int MARGIN = 6;

    private static final int COLOR_BACKGROUND = 0xB0101418;
    private static final int COLOR_BORDER = 0xFF3A4350;
    private static final int COLOR_HEALTH = 0xFFE53935;
    private static final int COLOR_HEALTH_LOST = 0xFFFFFFFF;
    private static final int COLOR_ABSORPTION = 0xFFFFC107;
    private static final int COLOR_BAR_EMPTY = 0xFF2A1014;
    private static final int COLOR_STAMINA_FULL = 0xFF4FC3F7;
    private static final int COLOR_STAMINA_CHARGING = 0xFF1E5F7A;
    private static final int COLOR_STAMINA_EMPTY = 0xFF0E2430;

    /** Vie affichée par la barre blanche « perdue », qui rattrape la vraie vie avec un peu de retard. */
    private static float shownHealth = -1;

    private V1Hud() {
    }

    private static boolean active(Minecraft mc) {
        return mc.player != null && !mc.options.hideGui && !mc.player.isSpectator()
                && V1Movement.isV1(ClientTransformationData.get(mc.player.getId()));
    }

    @SubscribeEvent
    static void registerHud(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "v1_hud"),
                (graphics, deltaTracker) -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (active(mc) && !mc.player.isCreative()) {
                        draw(graphics, mc, mc.player);
                    } else if (active(mc)) {
                        drawStaminaOnly(graphics);
                    }
                });
    }

    /** Pendant la transformation, on cache les cœurs et l'armure vanilla (remplacés par le panneau). */
    @SubscribeEvent
    static void hideVanilla(RenderGuiLayerEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (!active(mc)) {
            return;
        }
        if (event.getName().equals(VanillaGuiLayers.PLAYER_HEALTH) || event.getName().equals(VanillaGuiLayers.ARMOR_LEVEL)) {
            event.setCanceled(true);
        }
    }

    private static void draw(GuiGraphics g, Minecraft mc, LocalPlayer player) {
        int x = MARGIN;
        int y = g.guiHeight() - MARGIN - PANEL_HEIGHT;
        panel(g, x, y, PANEL_WIDTH, PANEL_HEIGHT);

        // ---- Vie : chiffre + barre
        float max = Math.max(1F, player.getMaxHealth());
        float health = Mth.clamp(player.getHealth(), 0F, max);
        float absorption = player.getAbsorptionAmount();
        if (shownHealth < 0 || shownHealth < health) {
            shownHealth = health;
        } else {
            shownHealth = Math.max(health, shownHealth - 0.08F); // la partie perdue fond doucement
        }

        String number = String.valueOf(Mth.ceil(health + absorption));
        g.pose().pushPose();
        g.pose().translate(x + 5, y + 5, 0);
        g.pose().scale(1.5F, 1.5F, 1F);
        g.drawString(mc.font, number, 0, 0, absorption > 0 ? COLOR_ABSORPTION : 0xFFFFFFFF, true);
        g.pose().popPose();

        int barX = x + 32;
        int barY = y + 7;
        int barW = PANEL_WIDTH - 37;
        int barH = 8;
        g.fill(barX, barY, barX + barW, barY + barH, COLOR_BAR_EMPTY);
        g.fill(barX, barY, barX + Math.round(barW * shownHealth / max), barY + barH, COLOR_HEALTH_LOST);
        g.fill(barX, barY, barX + Math.round(barW * health / max), barY + barH, COLOR_HEALTH);
        if (absorption > 0) {
            g.fill(barX, barY + barH - 2, barX + Math.round(barW * Math.min(1F, absorption / max)), barY + barH, COLOR_ABSORPTION);
        }

        // ---- Endurance : 3 segments
        stamina(g, x + 5, y + 22, PANEL_WIDTH - 10, 6);
    }

    /** En créatif (pas de vie à afficher) : juste l'endurance. */
    private static void drawStaminaOnly(GuiGraphics g) {
        int width = 84;
        int x = MARGIN;
        int y = g.guiHeight() - MARGIN - 14;
        panel(g, x, y, width + 10, 14);
        stamina(g, x + 5, y + 4, width, 6);
    }

    private static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, COLOR_BACKGROUND);
        g.fill(x, y, x + w, y + 1, COLOR_BORDER);
        g.fill(x, y + h - 1, x + w, y + h, COLOR_BORDER);
        g.fill(x, y, x + 1, y + h, COLOR_BORDER);
        g.fill(x + w - 1, y, x + w, y + h, COLOR_BORDER);
    }

    private static void stamina(GuiGraphics g, int x, int y, int width, int height) {
        int count = (int) V1Movement.STAMINA_MAX;
        int gap = 3;
        int segment = (width - gap * (count - 1)) / count;
        float stamina = V1MovementClient.stamina();
        for (int i = 0; i < count; i++) {
            int left = x + i * (segment + gap);
            float fill = Mth.clamp(stamina - i, 0F, 1F);
            g.fill(left, y, left + segment, y + height, COLOR_STAMINA_EMPTY);
            g.fill(left, y, left + Math.round(segment * fill), y + height,
                    fill >= 1F ? COLOR_STAMINA_FULL : COLOR_STAMINA_CHARGING);
        }
    }
}
