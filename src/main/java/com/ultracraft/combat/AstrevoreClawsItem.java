package com.ultracraft.combat;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Griffes d'Astrévore : tenues en main principale, une griffe sur chaque main (dessinées par
 * {@code AstrevoreClawsClient}). Clic gauche : coup normal ; clic droit : trois coups de griffe.
 */
public class AstrevoreClawsItem extends Item {
    /** Coup normal : 1 (poing) + 7 = 8 dégâts, 2 coups par seconde (4 - 2). */
    private static final double ATTACK_DAMAGE = 7.0;
    private static final double ATTACK_SPEED = -2.0;

    public AstrevoreClawsItem(Properties properties) {
        super(properties);
    }

    public static ItemAttributeModifiers attributes() {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, ATTACK_DAMAGE,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, ATTACK_SPEED,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }

    /** Clic droit : trois coups de griffe (droite, gauche, puis les deux), avec l'animation du joueur. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResultHolder.pass(stack);
        }
        if (player instanceof ServerPlayer serverPlayer && !AstrevoreClaws.startCombo(serverPlayer)) {
            return InteractionResultHolder.fail(stack);
        }
        player.getCooldowns().addCooldown(this, AstrevoreClaws.COOLDOWN_TICKS);
        // « consume » : pas de mouvement de bras vanilla, c'est l'animation des trois coups qui bouge les bras
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return true;
    }

    /** Comme une épée : on ne casse pas les blocs en créatif en tapant avec. */
    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return !player.isCreative();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.ultracraft.astrevore_claws.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
