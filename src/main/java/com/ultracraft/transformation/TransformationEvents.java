package com.ultracraft.transformation;

import com.ultracraft.Ultracraft;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Événements serveur liés aux transformations. */
@EventBusSubscriber(modid = Ultracraft.MODID)
public final class TransformationEvents {
    private TransformationEvents() {
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            TransformationManager.reapply(player);
        }
    }

    @SubscribeEvent
    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        // À la mort la transformation est perdue : on prévient le client.
        if (event.getEntity() instanceof ServerPlayer player) {
            TransformationManager.reapply(player);
        }
    }

    /** Quand un joueur en voit un autre, on lui envoie la transformation de celui-ci. */
    @SubscribeEvent
    static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer viewer) {
            PacketDistributor.sendToPlayer(viewer, TransformationManager.syncPayload(target));
        }
    }

    /** Un joueur transformé ne peut pas porter d'armure : elle retourne dans l'inventaire (ou tombe au sol s'il est plein). */
    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || TransformationManager.getActive(player) == null) {
            return;
        }
        boolean removed = false;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
                continue;
            }
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            player.setItemSlot(slot, ItemStack.EMPTY);
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
            removed = true;
        }
        if (removed) {
            player.displayClientMessage(Component.translatable("message.ultracraft.no_armor"), true);
        }
    }
}
