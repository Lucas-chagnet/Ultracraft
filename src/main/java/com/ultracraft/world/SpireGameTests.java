package com.ultracraft.world;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;

import javax.imageio.ImageIO;

import com.ultracraft.Ultracraft;
import com.ultracraft.boss.Astrevore;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Génère une pique de l'Astrévore avec le code du jeu, comme /place structure, puis vérifie le sommet plat de 15 blocs de rayon
 * et le boss posé dessus. Dessine aussi une coupe et une vue de dessus dans spire_test/ (dossier du jeu).
 * Lancer : ./gradlew runGameTestServer
 */
@GameTestHolder(Ultracraft.MODID)
@PrefixGameTestTemplate(false)
public class SpireGameTests {
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void spireGeneratesWithBossOnTop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Structure spire = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .get(ResourceLocation.fromNamespaceAndPath(Ultracraft.MODID, "astrevore_spire"));
        if (spire == null) {
            helper.fail("structure ultracraft:astrevore_spire introuvable");
            return;
        }
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO).offset(400, 0, 400));
        StructureStart start = spire.generate(level.registryAccess(), generator, generator.getBiomeSource(),
                level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), chunk, 0, level, biome -> true);
        if (!start.isValid()) {
            helper.fail("la pique ne s'est pas générée");
            return;
        }
        BoundingBox box = start.getBoundingBox();
        ChunkPos.rangeClosed(new ChunkPos(SectionPos.blockToSectionCoord(box.minX()), SectionPos.blockToSectionCoord(box.minZ())),
                new ChunkPos(SectionPos.blockToSectionCoord(box.maxX()), SectionPos.blockToSectionCoord(box.maxZ()))).forEach(cp ->
                start.placeInChunk(level, level.structureManager(), generator, level.getRandom(),
                        new BoundingBox(cp.getMinBlockX(), level.getMinBuildHeight(), cp.getMinBlockZ(),
                                cp.getMaxBlockX(), level.getMaxBuildHeight(), cp.getMaxBlockZ()), cp));

        int cx = chunk.getMiddleBlockX();
        int cz = chunk.getMiddleBlockZ();
        int top = AstrevoreSpirePiece.TOP_Y;
        dump(level, box, cx, cz);

        // sommet : disque plein de 15 blocs de rayon, rien au-delà ni au-dessus
        for (int[] d : new int[][] {{0, 0}, {15, 0}, {-15, 0}, {0, 15}, {0, -15}, {10, 10}, {-10, -10}}) {
            if (level.getBlockState(new BlockPos(cx + d[0], top, cz + d[1])).isAir()) {
                helper.fail("trou dans la plate-forme du sommet en " + d[0] + "," + d[1]);
                return;
            }
        }
        for (int[] d : new int[][] {{16, 0}, {-16, 0}, {0, 16}, {0, -16}}) {
            if (!level.getBlockState(new BlockPos(cx + d[0], top, cz + d[1])).isAir()) {
                helper.fail("la plate-forme dépasse 15 blocs de rayon en " + d[0] + "," + d[1] + " : " + level.getBlockState(new BlockPos(cx + d[0], top, cz + d[1])));
                return;
            }
        }
        for (int dx = -15; dx <= 15; dx++) {
            for (int dz = -15; dz <= 15; dz++) {
                if (!level.getBlockState(new BlockPos(cx + dx, top + 1, cz + dz)).isAir()) {
                    helper.fail("le sommet n'est pas plat en " + dx + "," + dz);
                    return;
                }
            }
        }
        List<Astrevore> bosses = level.getEntitiesOfClass(Astrevore.class, new AABB(cx - 16, top, cz - 16, cx + 16, top + 8, cz + 16));
        if (bosses.size() != 1) {
            helper.fail("attendu 1 Astrévore au sommet, trouvé " + bosses.size());
            return;
        }
        Ultracraft.LOGGER.info("Pique OK : base y={}, sommet y={}, boite {}", box.minY() + 20, top, box);
        bosses.get(0).discard();
        helper.succeed();
    }

    /** Coupe verticale par le centre et vue de dessus, aux couleurs de carte des blocs. */
    private static void dump(ServerLevel level, BoundingBox box, int cx, int cz) {
        int minY = Math.max(box.minY(), level.getMinBuildHeight());
        int maxY = AstrevoreSpirePiece.TOP_Y + 6;
        int w = box.getXSpan();
        int s = 2;
        BufferedImage side = new BufferedImage(w * s, (maxY - minY + 1) * s, BufferedImage.TYPE_INT_RGB);
        BufferedImage above = new BufferedImage(w * s, box.getZSpan() * s, BufferedImage.TYPE_INT_RGB);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < w; i++) {
            int x = box.minX() + i;
            for (int y = minY; y <= maxY; y++) {
                fill(side, i, maxY - y, s, color(level, pos.set(x, y, cz), 0x9DC3FF));
            }
            for (int j = 0; j < box.getZSpan(); j++) {
                int z = box.minZ() + j;
                int rgb = 0x9DC3FF;
                for (int y = maxY; y >= minY; y--) {
                    BlockState state = level.getBlockState(pos.set(x, y, z));
                    if (!state.isAir()) {
                        float k = 0.45F + 0.55F * (y - minY) / (float) (maxY - minY); // plus clair en haut
                        int c = state.getMapColor(level, pos).col;
                        rgb = (int) (((c >> 16) & 255) * k) << 16 | (int) (((c >> 8) & 255) * k) << 8 | (int) ((c & 255) * k);
                        break;
                    }
                }
                fill(above, i, j, s, rgb);
            }
        }
        try {
            File dir = new File("spire_test");
            dir.mkdirs();
            ImageIO.write(side, "png", new File(dir, "coupe.png"));
            ImageIO.write(above, "png", new File(dir, "dessus.png"));
        } catch (IOException e) {
            Ultracraft.LOGGER.warn("images de la pique non écrites", e);
        }
    }

    private static int color(ServerLevel level, BlockPos pos, int air) {
        BlockState state = level.getBlockState(pos);
        return state.isAir() ? air : state.getMapColor(level, pos).col;
    }

    private static void fill(BufferedImage img, int i, int j, int s, int rgb) {
        for (int a = 0; a < s; a++) {
            for (int b = 0; b < s; b++) {
                img.setRGB(i * s + a, j * s + b, rgb);
            }
        }
    }
}
