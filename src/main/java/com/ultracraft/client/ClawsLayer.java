package com.ultracraft.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;

/**
 * Griffes d'Astrévore sur les bras du joueur (voir {@link AstrevoreClawsClient#renderOnArms}).
 * C'est une couche « objet en main » : Player Animation Library ne garde que celles-là (et l'armure)
 * quand elle montre les bras du vrai modèle en 1re personne, pendant les trois coups. Elle ne dessine
 * pas les objets tenus (la couche vanilla s'en charge déjà), seulement les griffes.
 */
public class ClawsLayer extends PlayerItemInHandLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public ClawsLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> renderer,
                      ItemInHandRenderer itemInHandRenderer) {
        super(renderer, itemInHandRenderer);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        AstrevoreClawsClient.renderOnArms(poseStack, buffers, light, player, getParentModel(), partialTick);
    }
}
