package com.ultracraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ultracraft.Ultracraft;
import com.ultracraft.boss.Astrevore;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Selle de l'Astrévore, dessinée sur l'os du corps quand il en porte une : siège en cuir sur le dos (là où
 * s'assoit le cavalier), pommeau en métal orange comme ses réacteurs, sangles autour du ventre et étriers.
 * Coordonnées en unités Blockbench du modèle du dragon (y vers le haut, z vers la tête) : le dessus du dos
 * est à y = 12,6 et les flancs à x = ±4,8.
 */
final class AstrevoreSaddleLayer extends GeoRenderLayer<Astrevore> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "textures/entity/astrevore_saddle.png");
    private static final ModelPart SADDLE = build();

    AstrevoreSaddleLayer(GeoRenderer<Astrevore> renderer) {
        super(renderer);
    }

    private static ModelPart build() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("saddle", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-3F, 12.4F, -3.5F, 6F, 0.8F, 6F) // siège
                .texOffs(24, 0).addBox(-1F, 13.2F, 1.5F, 2F, 1.2F, 1F) // pommeau
                .texOffs(32, 0).addBox(-2.5F, 13.2F, -3.5F, 5F, 1F, 0.8F) // troussequin
                .texOffs(0, 8).addBox(4.8F, 5F, -1.2F, 0.3F, 7.6F, 1.2F) // sangle gauche
                .texOffs(4, 8).addBox(-5.1F, 5F, -1.2F, 0.3F, 7.6F, 1.2F) // sangle droite
                .texOffs(8, 8).addBox(-5.1F, 4.35F, -1.2F, 10.2F, 0.3F, 1.2F) // sous le ventre
                .texOffs(8, 11).addBox(3F, 12.4F, -1.2F, 1.8F, 0.3F, 1.2F) // du siège au flanc gauche
                .texOffs(16, 11).addBox(-4.8F, 12.4F, -1.2F, 1.8F, 0.3F, 1.2F) // ... et droit
                .texOffs(32, 8).addBox(5.1F, 7.4F, -1F, 0.5F, 1.2F, 0.8F) // étrier gauche
                .texOffs(36, 8).addBox(-5.6F, 7.4F, -1F, 0.5F, 1.2F, 0.8F), // étrier droit
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 32).bakeRoot();
    }

    @Override
    public void renderForBone(PoseStack poseStack, Astrevore dragon, GeoBone bone, RenderType renderType,
                              MultiBufferSource bufferSource, VertexConsumer buffer, float partialTick, int packedLight,
                              int packedOverlay) {
        if (dragon.isSaddled() && "body".equals(bone.getName())) {
            // GeckoLib reprend son propre tampon pour l'os suivant
            SADDLE.render(poseStack, bufferSource.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), packedLight,
                    packedOverlay);
        }
    }
}
