package com.ultracraft.boss;

import com.ultracraft.Ultracraft;
import com.ultracraft.weapon.ModEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Vérifie le butin de l'Astrévore : 4 ou 5 écailles à sa mort. Lancer : ./gradlew runGameTestServer */
@GameTestHolder(Ultracraft.MODID)
@PrefixGameTestTemplate(false)
public class AstrevoreGameTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void astrevoreDropsScales(GameTestHelper helper) {
        Astrevore boss = helper.spawn(ModEntities.ASTREVORE.get(), new BlockPos(1, 2, 1));
        BlockPos at = boss.blockPosition();
        boss.kill();
        helper.succeedWhen(() -> {
            int scales = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(10),
                            e -> e.getItem().is(Ultracraft.ASTREVORE_SCALE.get()))
                    .stream().mapToInt(e -> e.getItem().getCount()).sum();
            helper.assertTrue(scales >= 4 && scales <= 5, "attendu 4 ou 5 écailles, trouvé " + scales);
        });
    }
}
