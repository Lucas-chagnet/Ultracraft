package com.ultracraft.transformation;

import com.ultracraft.network.SyncTransformationPayload;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.neoforge.network.PacketDistributor;

/** Logique serveur : activer / désactiver une transformation. */
public final class TransformationManager {
    private TransformationManager() {
    }

    public static Transformation getActive(ServerPlayer player) {
        return Transformations.get(player.getData(ModAttachments.ACTIVE_TRANSFORMATION));
    }

    /**
     * Demande du joueur via la roue. id vide = se détransformer.
     * Choisir la transformation déjà active la désactive.
     */
    public static void select(ServerPlayer player, String id) {
        Transformation current = getActive(player);
        Transformation wanted = Transformations.get(id);

        if (wanted == null || wanted == current) {
            if (current != null) {
                deactivate(player, current);
                player.displayClientMessage(Component.translatable("message.ultracraft.detransformed"), true);
            }
            return;
        }

        if (current != null) {
            removeBonuses(player, current);
        }
        player.setData(ModAttachments.ACTIVE_TRANSFORMATION, wanted.id());
        applyBonuses(player, wanted);
        sync(player);

        ServerLevel level = player.serverLevel();
        level.playSound(null, player.blockPosition(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 1.0F, 0.8F);
        player.displayClientMessage(Component.translatable("message.ultracraft.transformed", wanted.displayName()), true);
    }

    private static void deactivate(ServerPlayer player, Transformation current) {
        removeBonuses(player, current);
        player.setData(ModAttachments.ACTIVE_TRANSFORMATION, "");
        sync(player);

        ServerLevel level = player.serverLevel();
        level.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8F, 1.0F);
    }

    /** Remet les bonus (ils ne sont pas sauvegardés, on les réapplique à la connexion). */
    public static void reapply(ServerPlayer player) {
        Transformation active = getActive(player);
        if (active != null) {
            applyBonuses(player, active);
        } else {
            // Id inconnu (transformation supprimée du mod) : on nettoie.
            player.setData(ModAttachments.ACTIVE_TRANSFORMATION, "");
        }
        sync(player);
    }

    private static void applyBonuses(ServerPlayer player, Transformation t) {
        for (int i = 0; i < t.bonuses().size(); i++) {
            Transformation.Bonus bonus = t.bonuses().get(i);
            AttributeInstance instance = player.getAttribute(bonus.attribute());
            if (instance != null && !instance.hasModifier(t.modifierId(i))) {
                instance.addTransientModifier(new AttributeModifier(t.modifierId(i), bonus.amount(), bonus.operation()));
            }
        }
    }

    private static void removeBonuses(ServerPlayer player, Transformation t) {
        for (int i = 0; i < t.bonuses().size(); i++) {
            AttributeInstance instance = player.getAttribute(t.bonuses().get(i).attribute());
            if (instance != null) {
                instance.removeModifier(t.modifierId(i));
            }
        }
    }

    /** Envoie l'état du joueur à lui-même et à tous les joueurs qui le voient. */
    public static void sync(ServerPlayer player) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, syncPayload(player));
    }

    public static SyncTransformationPayload syncPayload(ServerPlayer player) {
        return new SyncTransformationPayload(player.getId(), player.getData(ModAttachments.ACTIVE_TRANSFORMATION));
    }
}
