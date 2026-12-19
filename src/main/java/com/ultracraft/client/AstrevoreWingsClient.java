package com.ultracraft.client;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import com.mojang.math.Axis;
import com.ultracraft.Ultracraft;
import com.ultracraft.boss.Astrevore;
import com.ultracraft.flight.WingsFlight;
import com.ultracraft.weapon.ModParticles;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.loading.FileLoader;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Ailes d'Astrévore portées par un joueur : ce sont les ailes du modèle du dragon (os {@code wing_l} et
 * {@code wing_r} et tout ce qu'ils contiennent), avec sa texture, sa lueur et ses animations : celle du vol
 * quand on plane, celle du repos sinon (ailes alors rabattues vers l'arrière). Une modification des ailes
 * du dragon dans Blockbench se retrouve donc aussi sur le joueur. On vole avec la physique du dragon
 * ({@link WingsFlight}) : ici, les touches du vol et les flammes des réacteurs (sprint).
 */
@EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
public final class AstrevoreWingsClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation GEO =
            ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "geo/entity/astrevore.geo.json");
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "textures/entity/astrevore.png");
    private static final ResourceLocation ANIMATIONS =
            ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "animations/entity/astrevore.animation.json");
    /** Os du dragon gardés (avec leurs enfants) : le reste du dragon n'est pas dessiné. */
    private static final String[] WING_BONES = { "wing_l", "wing_r" };

    /** Taille des ailes sur le joueur par rapport au modèle Blockbench du dragon (~2 blocs d'envergure). */
    private static final float WING_SCALE = 0.55F;
    /**
     * Point du dragon (pixels Blockbench) posé sur le dos du joueur : entre les épaules des deux ailes, à peine
     * au-dessus de leur pivot pour que leur racine rentre un peu dans le dos au lieu de flotter.
     */
    private static final float ATTACH_X = 0F, ATTACH_Y = 11.5F, ATTACH_Z = 0.1F;
    /** Haut du dos du joueur (pixels du modèle, depuis le haut du torse ; z : la face arrière du torse). */
    private static final float BACK_Y = 2F, BACK_Z = 2F;
    /** Au sol, les ailes se rabattent (vers le bas du dos) de cet angle (radians). */
    private static final float FOLD = 0.95F;

    private static final Map<Integer, WingsPose> POSES = new HashMap<>();
    private static WingsRenderer renderer;

    private AstrevoreWingsClient() {
    }

    static boolean wearsWings(Player player) {
        return WingsFlight.wearsWings(player);
    }

    private static WingsRenderer renderer() {
        if (renderer == null) {
            renderer = new WingsRenderer();
        }
        return renderer;
    }

    /** Dessine les ailes sur le dos (appelé par la couche du joueur, dans le repère de son modèle). */
    static void renderOnBack(PoseStack poseStack, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                             PlayerModel<AbstractClientPlayer> model, float partialTick) {
        WingsPose pose = POSES.computeIfAbsent(player.getId(), id -> new WingsPose());
        pose.player = player;
        WingsRenderer wings = renderer();
        poseStack.pushPose();
        model.body.translateAndRotate(poseStack);
        poseStack.translate(0F, BACK_Y / 16F, BACK_Z / 16F);
        // le dos du dragon contre le dos du joueur : quart de tour autour de l'axe x. Le haut du dragon
        // (+y) part vers l'arrière du joueur, l'avant du dragon (+z, sa tête) vers le haut du joueur ;
        // couché en vol, le joueur a donc les ailes exactement comme le dragon
        poseStack.mulPose(Axis.XP.rotationDegrees(90F));
        poseStack.scale(WING_SCALE, WING_SCALE, WING_SCALE);
        poseStack.translate(-ATTACH_X / 16F, -ATTACH_Y / 16F, -ATTACH_Z / 16F);
        try {
            wings.render(poseStack, pose, buffers, null, null, light, partialTick);
        } finally {
            poseStack.popPose();
            wings.showWholeModel();
        }
    }

    // ------------------------------------------------------------------ état par joueur

    /** Ailes d'un joueur, pour GeckoLib : leur animation (vol / repos) et leur ouverture lissée. */
    static final class WingsPose implements GeoAnimatable {
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
        AbstractClientPlayer player;
        /** 0 : rabattues (au sol), 1 : déployées (en vol). */
        float spread;
        float spreadO;
        /** Réacteurs allumés (connu seulement pour le joueur local). */
        boolean boosting;

        boolean flying() {
            return player != null && (player.isFallFlying() || boosting);
        }

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            controllers.add(new AnimationController<>(this, "wings", 6, state -> {
                state.getController().setAnimationSpeed(boosting ? 1.8 : 1.0);
                return state.setAndContinue(flying() ? Astrevore.FLY : Astrevore.IDLE);
            }));
        }

        @Override
        public AnimatableInstanceCache getAnimatableInstanceCache() {
            return cache;
        }

        @Override
        public double getTick(Object object) {
            return player == null ? 0 : player.tickCount;
        }
    }

    // ------------------------------------------------------------------ modèle et rendu

    /**
     * Fichiers du dragon (modèle, texture, animations), mais avec sa propre copie des os : GeckoLib partage
     * sinon les mêmes os avec le dragon, et les poses de l'un déteindraient sur l'autre.
     */
    static final class WingsModel extends GeoModel<WingsPose> {
        private BakedGeoModel source;
        private BakedGeoModel copy;

        @Override
        public ResourceLocation getModelResource(WingsPose pose) {
            return GEO;
        }

        @Override
        public ResourceLocation getTextureResource(WingsPose pose) {
            return TEXTURE;
        }

        @Override
        public ResourceLocation getAnimationResource(WingsPose pose) {
            return ANIMATIONS;
        }

        @Override
        public BakedGeoModel getBakedModel(ResourceLocation location) {
            BakedGeoModel cached = GeckoLibCache.getBakedModels().get(location);
            if (cached == null) {
                return super.getBakedModel(location); // GeckoLib signale le fichier manquant
            }
            if (cached != source || copy == null) { // premier rendu, ou ressources rechargées (F3 + T)
                source = cached;
                copy = bakeCopy(location);
                if (copy == null) {
                    copy = cached;
                }
                getAnimationProcessor().setActiveModel(copy);
            }
            return copy;
        }

        private static BakedGeoModel bakeCopy(ResourceLocation location) {
            try {
                return BakedModelFactory.getForNamespace(location.getNamespace()).constructGeoModel(
                        GeometryTree.fromModel(FileLoader.loadModelFile(location, Minecraft.getInstance().getResourceManager())));
            } catch (RuntimeException e) {
                LOGGER.warn("Ailes d'Astrévore : copie du modèle impossible, os partagés avec le dragon", e);
                return null;
            }
        }

        @Override
        public void setCustomAnimations(WingsPose pose, long instanceId, AnimationState<WingsPose> state) {
            super.setCustomAnimations(pose, instanceId, state);
            // au sol : ailes rabattues vers l'arrière (la gauche est du côté +x du modèle)
            float fold = (1F - Mth.lerp((float) state.getPartialTick(), pose.spreadO, pose.spread)) * FOLD;
            getBone("wing_l").ifPresent(b -> b.setRotY(b.getRotY() + fold));
            getBone("wing_r").ifPresent(b -> b.setRotY(b.getRotY() - fold));
        }
    }

    /** Rendu GeckoLib d'un objet, réduit aux deux ailes et dessiné là où la couche du joueur l'a placé. */
    static final class WingsRenderer extends GeoObjectRenderer<WingsPose> {
        private BakedGeoModel lastModel;

        WingsRenderer() {
            super(new WingsModel());
            addRenderLayer(new AutoGlowingGeoLayer<>(this)); // lueur des réacteurs (astrevore_glowmask.png)
        }

        @Override
        public void preRender(PoseStack poseStack, WingsPose pose, BakedGeoModel model, MultiBufferSource bufferSource,
                              VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight,
                              int packedOverlay, int colour) {
            super.preRender(poseStack, pose, model, bufferSource, buffer, isReRender, partialTick, packedLight,
                    packedOverlay, colour);
            poseStack.translate(-0.5F, -0.51F, -0.5F); // GeckoLib centre un objet dans son bloc : pas ici
            lastModel = model;
            for (GeoBone bone : model.topLevelBones()) {
                keepOnlyWings(bone);
            }
        }

        private static void keepOnlyWings(GeoBone bone) {
            for (String wing : WING_BONES) {
                if (wing.equals(bone.getName())) {
                    showAll(bone);
                    return;
                }
            }
            bone.setHidden(true); // ses cubes ne sont pas dessinés...
            bone.setChildrenHidden(false); // ...mais on descend chercher les ailes dans ses enfants
            for (GeoBone child : bone.getChildBones()) {
                keepOnlyWings(child);
            }
        }

        private static void showAll(GeoBone bone) {
            bone.setHidden(false);
            for (GeoBone child : bone.getChildBones()) {
                showAll(child);
            }
        }

        /** Remet tout le modèle visible (sécurité si la copie a échoué et que les os sont partagés). */
        void showWholeModel() {
            if (lastModel != null) {
                for (GeoBone bone : lastModel.topLevelBones()) {
                    showAll(bone);
                }
            }
        }
    }

    /** Couche du joueur : les ailes dans le dos quand il les porte. */
    static final class WingsLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        WingsLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                           float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                           float netHeadYaw, float headPitch) {
            if (!player.isInvisible() && wearsWings(player)) {
                renderOnBack(poseStack, buffers, light, player, getParentModel(), partialTick);
            }
        }
    }

    @SubscribeEvent
    static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new WingsLayer(playerRenderer));
            }
        }
    }

    // ------------------------------------------------------------------ chaque tick : touches, ouverture, réacteurs

    /** Avant le tick du joueur : les touches du vol (le mouvement lui-même est dans WingsFlight). */
    @SubscribeEvent
    static void onClientTickPre(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        boolean free = mc.player != null && mc.screen == null && WingsFlight.isWingFlying(mc.player);
        WingsFlight.up = free && mc.options.keyJump.isDown();
        WingsFlight.boost = free && mc.options.keySprint.isDown();
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            POSES.clear();
            return;
        }
        LocalPlayer me = mc.player;
        boolean boost = WingsFlight.boost && WingsFlight.isWingFlying(me);
        if (boost) {
            POSES.computeIfAbsent(me.getId(), id -> new WingsPose()).player = me;
            jets(mc, me);
        }
        for (Iterator<Map.Entry<Integer, WingsPose>> it = POSES.entrySet().iterator(); it.hasNext();) {
            Map.Entry<Integer, WingsPose> entry = it.next();
            Entity entity = mc.level.getEntity(entry.getKey());
            if (!(entity instanceof AbstractClientPlayer player) || !wearsWings(player)) {
                it.remove();
                continue;
            }
            WingsPose pose = entry.getValue();
            pose.player = player;
            pose.boosting = player == me && boost;
            pose.spreadO = pose.spread;
            pose.spread += ((pose.flying() ? 1F : 0F) - pose.spread) * 0.2F;
        }
    }

    /** Réacteurs (la poussée est dans WingsFlight) : flammes de l'Astrévore derrière les ailes, souffle. */
    private static void jets(Minecraft mc, LocalPlayer me) {
        Vec3 look = me.getLookAngle();
        Vec3 v = me.getDeltaMovement();
        Vec3 side = look.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 center = me.position().add(0, me.getBbHeight() * 0.5, 0).subtract(look.scale(0.4));
        RandomSource random = me.getRandom();
        for (int s = -1; s <= 1; s += 2) {
            Vec3 p = center.add(side.scale(s * 0.7));
            for (int i = 0; i < 2; i++) {
                mc.level.addParticle(ModParticles.JET_FLAME.get(), p.x, p.y, p.z,
                        v.x * 0.5 - look.x * 0.45 + (random.nextDouble() - 0.5) * 0.06,
                        v.y * 0.5 - look.y * 0.45 + (random.nextDouble() - 0.5) * 0.06,
                        v.z * 0.5 - look.z * 0.45 + (random.nextDouble() - 0.5) * 0.06);
            }
        }
        if (me.tickCount % 6 == 0) {
            mc.level.playLocalSound(me.getX(), me.getY(), me.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH,
                    SoundSource.PLAYERS, 0.4F, 0.7F + random.nextFloat() * 0.1F, false);
        }
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        POSES.clear();
    }
}
