package com.ultracraft.combat;

import com.ultracraft.Ultracraft;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Trois coups de griffe d'Astrévore. Lancer : ./gradlew runGameTestServer */
@GameTestHolder(Ultracraft.MODID)
@PrefixGameTestTemplate(false)
public class AstrevoreClawsGameTests {
    /**
     * Un golem de fer devant le joueur prend 7, puis 7, puis 11 dégâts, chaque coup à son moment ;
     * un golem derrière lui n'est pas touché.
     */
    @GameTest(template = "empty", timeoutTicks = 80)
    public static void clawComboStrikesThreeTimes(GameTestHelper helper) {
        // loin de la structure de test (1 bloc), que le jeu entoure de murs de barrière invisibles
        for (int x = 2; x <= 6; x++) {
            for (int z = -1; z <= 8; z++) {
                helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        // joueur factice (pas un vrai joueur connecté : le mod n'a pas à lui envoyer de messages)
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos at = helper.absolutePos(new BlockPos(4, 1, 4));
        player.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0F, 0F); // regarde vers +Z
        player.setYHeadRot(0F);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Ultracraft.ASTREVORE_CLAWS.get()));
        IronGolem front = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(4, 1, 6));
        IronGolem behind = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(4, 1, 1));
        float full = front.getMaxHealth();

        helper.assertTrue(AstrevoreClaws.beginCombo(player), "les coups auraient dû commencer");
        helper.assertFalse(AstrevoreClaws.beginCombo(player), "pas de deuxième série pendant la première");
        helper.runAfterDelay(3, () -> expectHealth(helper, front, full, "avant le 1er coup"));
        helper.runAfterDelay(10, () -> expectHealth(helper, front, full - 7F, "après le coup de la griffe droite"));
        helper.runAfterDelay(26, () -> expectHealth(helper, front, full - 14F, "après le coup de la griffe gauche"));
        helper.runAfterDelay(42, () -> {
            expectHealth(helper, front, full - 25F, "après le coup des deux griffes");
            expectHealth(helper, behind, full, "le golem derrière le joueur");
        });
        helper.runAfterDelay(50, () -> {
            helper.assertFalse(AstrevoreClaws.isStriking(player), "les coups auraient dû être finis");
            helper.succeed();
        });
    }

    private static void expectHealth(GameTestHelper helper, IronGolem golem, float expected, String when) {
        helper.assertTrue(Math.abs(golem.getHealth() - expected) < 0.01F,
                "vie du golem " + when + " : attendu " + expected + ", trouvé " + golem.getHealth());
    }
}
