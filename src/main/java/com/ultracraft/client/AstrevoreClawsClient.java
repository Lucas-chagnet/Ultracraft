package com.ultracraft.client;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.ultracraft.Ultracraft;
import com.ultracraft.client.model.BbAnimation;
import com.ultracraft.client.model.BbModel;
import com.ultracraft.client.model.TransformationModels;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonConfiguration;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractFadeModifier;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import com.zigythebird.playeranimcore.easing.EasingType;
import com.zigythebird.playeranimcore.enums.PlayState;
import com.ultracraft.weapon.ModParticles;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/**
 * Griffes d'Astrévore côté client :
 * <ul>
 * <li>le modèle de l'utilisateur (weapons/astrevore_claws.bbmodel) est dessiné sur les deux bras du joueur,
 * en 3e personne ({@link ClawsLayer}) comme en 1re personne, et suit donc ses animations ;</li>
 * <li>les trois coups jouent l'animation du joueur « 3_coups_de_griffe » (Player Animation Library) ;</li>
 * <li>à chaque coup, l'animation « slash » du modèle des griffes replie les griffes de la main qui frappe.</li>
 * </ul>
 */
@EventBusSubscriber(modid = Ultracraft.MODID, value = Dist.CLIENT)
public final class AstrevoreClawsClient {
    /** Couche d'animation de Player Animation Library (au-dessus des emotes, qui sont à 1000). */
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "astrevore_claws");
    private static final int LAYER_PRIORITY = 1500;
    /** Animation du joueur (player_animations/joueur.json, faite par l'utilisateur). */
    private static final ResourceLocation COMBO_ANIMATION = ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "3_coups_de_griffe");
    private static final float COMBO_SECONDS = 2.25F;
    private static final int FADE_IN_TICKS = 3;

    /** Modèle des griffes et son animation de coup. */
    private static final String MODEL = "astrevore_claws";
    private static final String SLASH_ANIMATION = "slash";
    /**
     * Le fichier contient une griffe de chaque côté, l'une le miroir de l'autre. On dessine la droite
     * sur le bras droit et son miroir sur le bras gauche : l'animation « slash », faite sur la droite,
     * marche ainsi sur les deux mains. (Noms possibles : griffe_droite / griffe_gauche, sinon ceux du fichier.)
     */
    private static final String[] RIGHT_CLAW_BONES = { "griffe_droite", "bone12" };
    private static final String[] LEFT_CLAW_BONES = { "griffe_gauche", "bone13" };
    /** Pivot de l'épaule droite dans le modèle du joueur de Blockbench (joueur_animations.bbmodel). */
    private static final float[] RIGHT_SHOULDER = { 5F, 22F, 0F };
    /**
     * Décalage de la griffe droite (pixels) pour centrer son gant sur l'axe du bras (x = 6, z = 0) :
     * dans le fichier, le gant est 1 pixel trop à l'extérieur.
     */
    private static final float[] RIGHT_CLAW_FIT = { -1.0F, 0F, 0F };
    /** Bras fins (skin « Alex ») : 3 pixels de large, leur axe est un demi-pixel plus près du corps. */
    private static final float SLIM_ARM_SHIFT = -0.5F;

    /** Moments (secondes après le début des trois coups) où les griffes se replient, main droite et gauche. */
    private static final float[] RIGHT_SLASHES = { 0.0F, 1.6F };
    private static final float[] LEFT_SLASHES = { 0.77F, 1.6F };

    /** Joueur (id) -> son tickCount au début de ses trois coups. */
    private static final Map<Integer, Integer> COMBO_START = new HashMap<>();

    /**
     * Les trois pointes jaunes de la griffe droite (pixels du fichier, telles que dessinées) : base puis bout.
     * Elles remontent vers le coude ; la flamme rouge de l'Astrévore sort de leur bout, dans leur direction.
     */
    private static final float[][][] YELLOW_SPIKES = {
            { { 10.61F, 16.21F, -1.89F }, { 11.66F, 18.61F, -2.34F } },
            { { 10.77F, 16.21F, -0.02F }, { 11.91F, 18.61F, -0.02F } },
            { { 10.51F, 16.21F, 1.93F }, { 11.52F, 18.61F, 2.47F } } };
    /** Joueur et bras -> dernier tick où ses flammes sont sorties (une fois par tick, pas à chaque image). */
    private static final Map<Integer, Integer> LAST_FLAME_TICK = new HashMap<>();

    private AstrevoreClawsClient() {
    }

    // ---------------------------------------------------------------- animation du joueur

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, LAYER_PRIORITY,
                player -> {
                    // rien ne joue de lui-même : on déclenche l'animation à chaque série de coups
                    PlayerAnimationController controller = new PlayerAnimationController(player,
                            (c, data, setter) -> PlayState.STOP);
                    // 1re personne : on voit les bras du vrai modèle (avec les griffes) faire les coups
                    controller.setFirstPersonMode(FirstPersonMode.THIRD_PERSON_MODEL);
                    controller.setFirstPersonConfiguration(new FirstPersonConfiguration()
                            .setShowRightArm(true).setShowLeftArm(true)
                            .setShowRightItem(false).setShowLeftItem(false));
                    // plus fluide : courbes douces entre les keyframes (« Smooth » de Blockbench), même
                    // si l'animation est exportée en linéaire
                    controller.setOverrideEasingType(EasingType.CATMULLROM);
                    return controller;
                }));
    }

    /** Message du serveur : ce joueur commence (ou arrête) ses trois coups de griffe. */
    public static void onCombo(int entityId, boolean start) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(entityId) instanceof AbstractClientPlayer player)) {
            return;
        }
        PlayerAnimationController controller =
                PlayerAnimationAccess.getPlayerAnimationLayer(player, LAYER) instanceof PlayerAnimationController c ? c : null;
        if (start) {
            COMBO_START.put(entityId, player.tickCount);
            // fondu depuis la pose du moment (bras qui balancent en marchant…) au lieu de sauter d'un coup
            if (controller != null && !controller.replaceAnimationWithFade(
                    AbstractFadeModifier.standardFadeIn(FADE_IN_TICKS, EasingType.EASE_IN_OUT_SINE), COMBO_ANIMATION)) {
                Ultracraft.LOGGER.warn("Animation du joueur introuvable : {}", COMBO_ANIMATION);
            }
        } else {
            COMBO_START.remove(entityId);
            if (controller != null) {
                controller.stopTriggeredAnimation();
            }
        }
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        COMBO_START.clear();
        LAST_FLAME_TICK.clear();
    }

    // ---------------------------------------------------------------- dessin des griffes

    public static boolean holdsClaws(Player player) {
        return player.getMainHandItem().is(Ultracraft.ASTREVORE_CLAWS.get());
    }

    /** Joueur transformé (V1…) : son modèle remplace celui du joueur, pas de griffes. */
    private static boolean isTransformed(Player player) {
        return !ClientTransformationData.get(player.getId()).isEmpty();
    }

    /** Ajoute le dessin des griffes aux deux modèles de joueur (bras normaux et bras fins). */
    @SubscribeEvent
    static void addLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new ClawsLayer(renderer, event.getContext().getItemInHandRenderer()));
            }
        }
    }

    /** En main, les griffes ne lèvent pas le bras comme un objet : les bras restent le long du corps. */
    @SubscribeEvent
    static void registerItemExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                return HumanoidModel.ArmPose.EMPTY;
            }
        }, Ultracraft.ASTREVORE_CLAWS.get());
    }

    /** 3e personne : une griffe sur chaque bras du modèle (appelé par {@link ClawsLayer}). */
    static void renderOnArms(PoseStack poseStack, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                             PlayerModel<AbstractClientPlayer> model, float partialTick) {
        if (!holdsClaws(player) || player.isInvisible() || isTransformed(player)) {
            return;
        }
        if (model.rightArm.visible) {
            renderClaw(poseStack, buffers, light, player, model.rightArm, true, partialTick, -1F, true);
        }
        if (model.leftArm.visible) {
            renderClaw(poseStack, buffers, light, player, model.leftArm, false, partialTick, -1F, true);
        }
    }

    /**
     * 1re personne (hors des trois coups, où Player Animation Library montre les bras du vrai modèle) :
     * les deux bras sont dessinés comme une main vide, chacun avec sa griffe ; l'objet de l'autre main est caché.
     */
    @SubscribeEvent
    static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        AbstractClientPlayer player = mc.player;
        if (player == null || !holdsClaws(player) || player.isInvisible() || isTransformed(player)) {
            return;
        }
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        boolean mainRight = player.getMainArm() == HumanoidArm.RIGHT;
        float swing = event.getSwingProgress();
        renderFirstPersonArm(event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), player,
                mainRight, swing, event.getEquipProgress(), event.getPartialTick(), swing);
        renderFirstPersonArm(event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), player,
                !mainRight, 0F, event.getEquipProgress(), event.getPartialTick(), -1F);
    }

    /** Comme le bras vide vanilla (ItemInHandRenderer#renderPlayerArm), puis sa griffe. */
    private static void renderFirstPersonArm(PoseStack poseStack, MultiBufferSource buffers, int light,
                                             AbstractClientPlayer player, boolean right, float swing, float equip,
                                             float partialTick, float attackSwing) {
        float f = right ? 1F : -1F;
        float sqrtSwing = Mth.sqrt(swing);
        poseStack.pushPose();
        poseStack.translate(f * (-0.3F * Mth.sin(sqrtSwing * Mth.PI) + 0.64000005F),
                0.4F * Mth.sin(sqrtSwing * Mth.TWO_PI) - 0.6F - equip * 0.6F,
                -0.4F * Mth.sin(swing * Mth.PI) - 0.71999997F);
        poseStack.mulPose(Axis.YP.rotationDegrees(f * 45F));
        poseStack.mulPose(Axis.YP.rotationDegrees(f * Mth.sin(sqrtSwing * Mth.PI) * 70F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(f * Mth.sin(swing * swing * Mth.PI) * -20F));
        poseStack.translate(f * -1F, 3.6F, 3.5F);
        poseStack.mulPose(Axis.ZP.rotationDegrees(f * 120F));
        poseStack.mulPose(Axis.XP.rotationDegrees(200F));
        poseStack.mulPose(Axis.YP.rotationDegrees(f * -135F));
        poseStack.translate(f * 5.6F, 0F, 0F);
        if (Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer) {
            if (right) {
                renderer.renderRightHand(poseStack, buffers, light, player);
            } else {
                renderer.renderLeftHand(poseStack, buffers, light, player);
            }
            PlayerModel<AbstractClientPlayer> model = renderer.getModel();
            renderClaw(poseStack, buffers, light, player, right ? model.rightArm : model.leftArm, right, partialTick,
                    attackSwing, false);
        }
        poseStack.popPose();
    }

    /**
     * Dessine une griffe dans le repère d'un bras du modèle vanilla. Le modèle des griffes est en pixels
     * Blockbench (Y vers le haut, bras droit vers +X) ; le bras vanilla a Y vers le bas et X inversé.
     * @param attackSwing progression d'un coup normal (1re personne), ou -1 pour la lire sur le joueur
     * @param inWorld     vrai si le repère est celui du monde (3e personne) : les pointes jaunes crachent alors des flammes
     */
    private static void renderClaw(PoseStack poseStack, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                                   ModelPart arm, boolean right, float partialTick, float attackSwing,
                                   boolean inWorld) {
        BbModel claws = TransformationModels.weapon(MODEL);
        BbModel.Bone rightClaw = bone(claws, RIGHT_CLAW_BONES);
        if (claws == null || rightClaw == null) {
            return;
        }
        BbModel.Bone leftClaw = bone(claws, LEFT_CLAW_BONES);
        if (leftClaw != null) {
            leftClaw.setHidden(true); // le bras gauche reçoit le miroir de la griffe droite
        }
        boolean slim = player.getSkin().model() == PlayerSkin.Model.SLIM;

        poseStack.pushPose();
        arm.translateAndRotate(poseStack);
        poseStack.scale(-1F / 16F, -1F / 16F, 1F / 16F);
        poseStack.translate(right ? -RIGHT_SHOULDER[0] : RIGHT_SHOULDER[0], -RIGHT_SHOULDER[1], -RIGHT_SHOULDER[2]);
        if (!right) {
            poseStack.scale(-1F, 1F, 1F);
        }
        poseStack.translate(RIGHT_CLAW_FIT[0] + (slim ? SLIM_ARM_SHIFT : 0F), RIGHT_CLAW_FIT[1], RIGHT_CLAW_FIT[2]);

        claws.resetPose();
        BbAnimation slash = claws.animation(SLASH_ANIMATION);
        if (slash != null) {
            float t = slashTime(player, right, partialTick, attackSwing, slash.length());
            if (t >= 0F) {
                slash.applySmooth(claws, t, 1F);
            }
        }
        claws.render(poseStack, buffers.getBuffer(RenderType.entityCutoutNoCull(claws.texture())), light,
                OverlayTexture.NO_OVERLAY);
        if (inWorld) {
            emitFlames(poseStack, player, right, partialTick);
        }
        poseStack.popPose();
    }

    /**
     * Flammes rouges de l'Astrévore (en petit) au bout des pointes jaunes, dans leur direction : un filet
     * au repos, un vrai jet pendant les coups. Le repère de dessin va des pixels du fichier jusqu'au monde
     * (autour de la caméra), ce qui donne la vraie position des pointes, même pendant les animations.
     */
    private static void emitFlames(PoseStack poseStack, AbstractClientPlayer player, boolean right, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.screen != null || mc.isPaused()) {
            return; // pas pour le joueur dessiné dans l'inventaire (son repère n'est pas celui du monde)
        }
        Integer last = LAST_FLAME_TICK.put(player.getId() * 2 + (right ? 1 : 0), player.tickCount);
        if (last != null && last == player.tickCount) {
            return;
        }
        boolean striking = COMBO_START.containsKey(player.getId()) || player.getAttackAnim(partialTick) > 0F;
        Matrix4f pose = poseStack.last().pose();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        RandomSource random = mc.level.getRandom();
        for (float[][] spike : YELLOW_SPIKES) {
            Vector3f base = pose.transformPosition(spike[0][0], spike[0][1], spike[0][2], new Vector3f());
            Vector3f tip = pose.transformPosition(spike[1][0], spike[1][1], spike[1][2], new Vector3f());
            Vector3f dir = tip.sub(base, new Vector3f());
            if (dir.lengthSquared() < 1e-8F) {
                continue;
            }
            dir.normalize();
            int count = striking ? 2 : (random.nextFloat() < 0.45F ? 1 : 0);
            for (int i = 0; i < count; i++) {
                double speed = (striking ? 0.09 : 0.045) + random.nextDouble() * 0.03;
                double along = random.nextDouble() * 0.05; // juste au-delà du bout
                mc.level.addParticle(ModParticles.CLAW_FLAME.get(),
                        camera.x + tip.x + dir.x * along, camera.y + tip.y + dir.y * along, camera.z + tip.z + dir.z * along,
                        dir.x * speed + (random.nextDouble() - 0.5) * 0.012,
                        dir.y * speed + (random.nextDouble() - 0.5) * 0.012,
                        dir.z * speed + (random.nextDouble() - 0.5) * 0.012);
            }
        }
    }

    private static BbModel.Bone bone(BbModel model, String[] names) {
        if (model == null) {
            return null;
        }
        for (String name : names) {
            BbModel.Bone bone = model.bone(name);
            if (bone != null) {
                return bone;
            }
        }
        return null;
    }

    /** Temps de l'animation « slash » pour cette main, ou -1 si ses griffes sont au repos. */
    private static float slashTime(AbstractClientPlayer player, boolean right, float partialTick, float attackSwing,
                                   float length) {
        Integer start = COMBO_START.get(player.getId());
        if (start != null) {
            float elapsed = (player.tickCount + partialTick - start) / 20F;
            if (elapsed > COMBO_SECONDS + 0.5F) {
                COMBO_START.remove(player.getId());
            } else {
                for (float at : right ? RIGHT_SLASHES : LEFT_SLASHES) {
                    if (elapsed >= at && elapsed < at + length) {
                        return elapsed - at;
                    }
                }
                return -1F;
            }
        }
        // coup normal (clic gauche) : les griffes de la main qui frappe se replient pendant le geste
        boolean mainArm = (player.getMainArm() == HumanoidArm.RIGHT) == right;
        float swing = attackSwing >= 0F ? attackSwing : (mainArm ? player.getAttackAnim(partialTick) : 0F);
        return swing > 0F ? swing * length : -1F;
    }
}
