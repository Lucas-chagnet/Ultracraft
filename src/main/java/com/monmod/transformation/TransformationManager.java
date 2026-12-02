package com.monmod.transformation;

import com.monmod.network.SyncTransformationPayload;

import net.minecraft.core.particles.ParticleTypes;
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
                player.displayClientMessage(Component.translatable("message.monmod.detransformed"), true);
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
        level.sendParticles(wanted.auraParticle(), player.getX(), player.getY() + 1.0, player.getZ(),
                60, 0.6, 1.0, 0.6, 0.15);
        player.displayClientMessage(Component.translatable("message.monmod.transformed", wanted.displayName()), true);
    }

    private static void deactivate(ServerPlayer player, Transformation current) {
        removeBonuses(player, current);
        player.setData(ModAttachments.ACTIVE_TRANSFORMATION, "");
        sync(player);

        ServerLevel level = player.serverLevel();
        level.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8F, 1.0F);
        level.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 1.0, player.getZ(),
                30, 0.4, 0.8, 0.4, 0.02);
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

    public static void sync(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player,
                new SyncTransformationPayload(player.getData(ModAttachments.ACTIVE_TRANSFORMATION)));
    }
}
