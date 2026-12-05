package com.ultracraft.client;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix4f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.ultracraft.network.SelectTransformationPayload;
import com.ultracraft.transformation.Transformation;
import com.ultracraft.transformation.Transformations;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Roue de sélection radiale (fixe, elle ne tourne pas).
 * Maintenir la touche, viser une part avec la souris, relâcher (ou cliquer).
 * Le centre = annuler / se détransformer.
 */
public class TransformationWheelScreen extends Screen {
    private static final float INNER_RADIUS = 34F;
    private static final float OUTER_RADIUS = 96F;
    private static final float GAP = 0.04F; // espace entre les parts, en radians

    private final List<Transformation> entries = new ArrayList<>(Transformations.all());
    /** Index survolé : -1 = centre. */
    private int hovered = -1;

    public TransformationWheelScreen() {
        super(Component.translatable("screen.ultracraft.transformation_wheel"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Léger assombrissement, sans le flou par défaut.
        graphics.fill(0, 0, width, height, 0x60000000);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        float cx = width / 2F;
        float cy = height / 2F;
        hovered = computeHovered(mouseX - cx, mouseY - cy);
        String active = localActive();

        graphics.flush();
        int n = entries.size();
        float slice = (float) (Math.PI * 2 / Math.max(n, 1));
        float gap = n > 1 ? GAP : 0F;

        for (int i = 0; i < n; i++) {
            Transformation t = entries.get(i);
            float start = startAngle(i, slice) + gap / 2;
            float end = start + slice - gap;
            boolean isHovered = i == hovered;
            boolean isActive = t.id().equals(active);

            int fill = withAlpha(t.color(), isHovered ? 0xE0 : 0x90);
            float outer = isHovered ? OUTER_RADIUS + 6 : OUTER_RADIUS;
            drawArc(graphics, cx, cy, INNER_RADIUS + 4, outer, start, end, fill);
            if (isActive) {
                // Liseré blanc sur la transformation active.
                drawArc(graphics, cx, cy, outer, outer + 3, start, end, 0xFFFFFFFF);
            }
        }

        // Centre
        drawArc(graphics, cx, cy, 0, INNER_RADIUS, 0, (float) (Math.PI * 2),
                hovered == -1 ? 0xD0505050 : 0xA0202020);

        // Textes
        for (int i = 0; i < n; i++) {
            Transformation t = entries.get(i);
            double mid = startAngle(i, slice) + slice / 2;
            float r = (INNER_RADIUS + OUTER_RADIUS) / 2 + 4;
            int tx = (int) (cx + Math.cos(mid) * (n == 1 ? 0 : r));
            int ty = (int) (cy + Math.sin(mid) * (n == 1 ? -r : r)) - 4;
            graphics.drawCenteredString(font, t.displayName(), tx, ty, 0xFFFFFFFF);
        }

        Component center = active.isEmpty()
                ? Component.translatable("screen.ultracraft.wheel.cancel")
                : Component.translatable("screen.ultracraft.wheel.detransform");
        graphics.drawCenteredString(font, center, (int) cx, (int) cy - 4, 0xFFFFFFFF);
        graphics.drawCenteredString(font, title, (int) cx, (int) (cy - OUTER_RADIUS - 22), 0xFFFFFFFF);
    }

    private String localActive() {
        return minecraft == null || minecraft.player == null ? "" : ClientTransformationData.get(minecraft.player.getId());
    }

    /** Les parts commencent en haut (-90°) et tournent dans le sens horaire. */
    private static float startAngle(int index, float slice) {
        return (float) (-Math.PI / 2) - slice / 2 + index * slice;
    }

    private int computeHovered(double dx, double dy) {
        if (entries.isEmpty() || dx * dx + dy * dy < INNER_RADIUS * INNER_RADIUS) {
            return -1;
        }
        float slice = (float) (Math.PI * 2 / entries.size());
        double angle = Math.atan2(dy, dx) - startAngle(0, slice);
        angle = ((angle % (Math.PI * 2)) + Math.PI * 2) % (Math.PI * 2);
        return Math.min((int) (angle / slice), entries.size() - 1);
    }

    private void confirm() {
        String id = "";
        if (hovered >= 0) {
            id = entries.get(hovered).id();
        } else if (localActive().isEmpty()) {
            onClose(); // centre sans transformation active = annuler
            return;
        }
        PacketDistributor.sendToServer(new SelectTransformationPayload(id));
        onClose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            hovered = computeHovered(mouseX - width / 2D, mouseY - height / 2D);
            confirm();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (ModKeyMappings.TRANSFORMATION_WHEEL.matches(keyCode, scanCode)) {
            confirm();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    private static int withAlpha(int argb, int alpha) {
        return (alpha << 24) | (argb & 0x00FFFFFF);
    }

    /** Dessine un anneau (ou disque si rIn = 0) entre deux angles. */
    private static void drawArc(GuiGraphics graphics, float cx, float cy, float rIn, float rOut,
                                float a0, float a1, int argb) {
        Matrix4f matrix = graphics.pose().last().pose();
        int a = argb >>> 24, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int steps = Math.max(2, (int) Math.ceil((a1 - a0) / (Math.PI / 48)));
        for (int s = 0; s < steps; s++) {
            float t0 = a0 + (a1 - a0) * s / steps;
            float t1 = a0 + (a1 - a0) * (s + 1) / steps;
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0);
            float c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            buffer.addVertex(matrix, cx + c0 * rIn, cy + s0 * rIn, 0).setColor(r, g, b, a);
            buffer.addVertex(matrix, cx + c0 * rOut, cy + s0 * rOut, 0).setColor(r, g, b, a);
            buffer.addVertex(matrix, cx + c1 * rOut, cy + s1 * rOut, 0).setColor(r, g, b, a);
            buffer.addVertex(matrix, cx + c1 * rIn, cy + s1 * rIn, 0).setColor(r, g, b, a);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());

        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }
}
