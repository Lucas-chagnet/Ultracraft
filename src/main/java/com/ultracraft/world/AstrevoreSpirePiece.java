package com.ultracraft.world;

import com.ultracraft.boss.Astrevore;
import com.ultracraft.weapon.ModEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * La pique elle-même, générée par formule (pas de schéma) : un cône aux flancs creusés, strié d'arêtes,
 * entouré de quelques aiguilles plus petites, en roches mêlées (pierre, andésite, diorite, granite, tuf, calcite)
 * avec des replats d'herbe et de mousse. Le sommet est coupé net en un disque de 15 blocs de rayon,
 * où l'Astrévore apparaît.
 */
public class AstrevoreSpirePiece extends StructurePiece {
    /** Altitude du sommet : environ 20 blocs au-dessus des plus hauts pics des montagnes. */
    public static final int TOP_Y = 280;
    /** Rayon du disque plat du sommet : 15 blocs (31 de diamètre). */
    private static final int SUMMIT_RADIUS = 15;
    private static final double TOP_RADIUS = 16.5;
    private static final double BASE_RADIUS = 48;
    /** Profondeur des fondations sous le sol, pour ne jamais flotter. */
    private static final int ROOTS = 20;
    /** Demi-largeur de la boîte (moins de 8 tronçons, la portée des références de structure). */
    private static final int REACH = 62;

    private final BlockPos base;
    private final long seed;
    private double[] phase;
    /** Aiguilles secondaires : x, z, hauteur, rayon, phase. */
    private double[][] needles;

    public AstrevoreSpirePiece(BlockPos base, long seed) {
        super(ModStructures.ASTREVORE_SPIRE_PIECE.get(), 0, box(base));
        this.base = base;
        this.seed = seed;
        shape();
    }

    public AstrevoreSpirePiece(CompoundTag tag) {
        super(ModStructures.ASTREVORE_SPIRE_PIECE.get(), tag);
        this.base = new BlockPos(tag.getInt("BX"), tag.getInt("BY"), tag.getInt("BZ"));
        this.seed = tag.getLong("Seed");
        shape();
    }

    private static BoundingBox box(BlockPos base) {
        return new BoundingBox(base.getX() - REACH, base.getY() - ROOTS, base.getZ() - REACH,
                base.getX() + REACH, TOP_Y + 1, base.getZ() + REACH);
    }

    /** Tire, depuis la graine, tout ce qui varie d'une pique à l'autre. */
    private void shape() {
        RandomSource r = RandomSource.create(seed);
        phase = new double[8];
        for (int i = 0; i < phase.length; i++) {
            phase[i] = r.nextDouble() * Math.PI * 2;
        }
        needles = new double[4 + r.nextInt(3)][];
        for (int i = 0; i < needles.length; i++) {
            double a = Math.PI * 2 * (i + r.nextDouble() * 0.6) / needles.length;
            double d = 26 + r.nextDouble() * 20;
            needles[i] = new double[] {
                    base.getX() + Math.cos(a) * d, base.getZ() + Math.sin(a) * d,
                    25 + r.nextDouble() * 65, 8 + r.nextDouble() * 9, r.nextDouble() * Math.PI * 2};
        }
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("BX", base.getX());
        tag.putInt("BY", base.getY());
        tag.putInt("BZ", base.getZ());
        tag.putLong("Seed", seed);
    }

    /** Rayon de la pique principale à cette altitude, dans cette direction. */
    private double spireRadius(int y, double angle) {
        double t = Mth.clamp((y - base.getY()) / (double) (TOP_Y - base.getY()), 0, 1);
        double r = TOP_RADIUS + (BASE_RADIUS - TOP_RADIUS) * Math.pow(1 - t, 1.8); // flancs creusés : une aiguille
        double ridges = 0.14 * Math.sin(5 * angle + phase[0] + t * 4)
                + 0.08 * Math.sin(9 * angle + phase[1] - t * 7)
                + 0.05 * Math.sin(y * 0.21 + phase[2]);
        r *= 1 + ridges * (1 - 0.75 * t); // arêtes marquées en bas, pointe presque ronde
        return t > 0.9 ? Math.max(r, TOP_RADIUS) : r;
    }

    private boolean solid(int x, int y, int z) {
        if (y > TOP_Y || y < base.getY() - ROOTS) {
            return false;
        }
        int dx = x - base.getX();
        int dz = z - base.getZ();
        if (y == TOP_Y) {
            return dx * dx + dz * dz <= SUMMIT_RADIUS * SUMMIT_RADIUS + SUMMIT_RADIUS; // disque plat de 15 de rayon
        }
        double d = Math.sqrt(dx * dx + dz * dz);
        double rough = (hash(x, y, z, 1) - 0.5) * 0.9; // surface rugueuse, pas lisse
        if (d <= spireRadius(Math.max(y, base.getY()), Math.atan2(dz, dx)) + rough) {
            return true;
        }
        for (double[] n : needles) {
            double h = y - base.getY();
            if (h > n[2]) {
                continue;
            }
            double t = Math.max(h, 0) / n[2];
            double nd = Math.hypot(x - n[0], z - n[1]);
            double nr = n[3] * Math.pow(1 - t, 1.3) * (1 + 0.15 * Math.sin(4 * Math.atan2(z - n[1], x - n[0]) + n[4]));
            if (nd <= nr + rough) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minX = Math.max(boundingBox.minX(), chunkBox.minX());
        int maxX = Math.min(boundingBox.maxX(), chunkBox.maxX());
        int minZ = Math.max(boundingBox.minZ(), chunkBox.minZ());
        int maxZ = Math.min(boundingBox.maxZ(), chunkBox.maxZ());
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                boolean above = false; // le bloc du dessus est-il de la pique ?
                for (int y = TOP_Y; y >= boundingBox.minY(); y--) {
                    boolean here = solid(x, y, z);
                    if (here) {
                        pos.set(x, y, z);
                        level.setBlock(pos, material(x, y, z, !above), Block.UPDATE_CLIENTS);
                        if (!above && y < TOP_Y - 1) { // pas de touffe au ras de la plate-forme
                            decorate(level, pos.above(), x, y, z);
                        }
                    }
                    above = here;
                }
            }
        }
        spawnBoss(level, chunkBox);
    }

    /** Une touffe d'herbe ou une fougère sur les replats verts. */
    private void decorate(WorldGenLevel level, BlockPos above, int x, int y, int z) {
        BlockState ground = material(x, y, z, true);
        if (!ground.is(Blocks.GRASS_BLOCK) || !level.getBlockState(above).isAir()) {
            return;
        }
        double h = hash(x, y, z, 7);
        if (h < 0.22) {
            level.setBlock(above, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_CLIENTS);
        } else if (h < 0.28) {
            level.setBlock(above, Blocks.FERN.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private BlockState material(int x, int y, int z, boolean top) {
        int dx = x - base.getX();
        int dz = z - base.getZ();
        if (y == TOP_Y) {
            return summit(dx, dz, x, z);
        }
        double t = Mth.clamp((y - base.getY()) / (double) (TOP_Y - base.getY()), 0, 1);
        double h = hash(x, y, z, 3);
        if (top && y >= base.getY() - 1 && hash(x, y, z, 5) < 0.8 - 0.65 * t) {
            return h < 0.82 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.MOSS_BLOCK.defaultBlockState(); // du vert
        }
        if (h < 0.07) {
            return Blocks.COBBLESTONE.defaultBlockState();
        }
        if (t < 0.12 && h < 0.18) {
            return Blocks.MOSSY_COBBLESTONE.defaultBlockState();
        }
        if (t > 0.7 && h > 0.9) {
            return Blocks.CALCITE.defaultBlockState(); // veines claires vers la pointe
        }
        // poches de roches mêlées, aux contours irréguliers (bruit 3D à deux échelles)
        double n = noise(x, y, z, 11, 20) * 0.7 + noise(x, y, z, 4, 21) * 0.3 + (hash(x, y, z, 4) - 0.5) * 0.08;
        double kind = noise(x, y, z, 15, 22);
        if (n > 0.66) {
            return kind < 0.5 ? Blocks.DIORITE.defaultBlockState() : Blocks.GRANITE.defaultBlockState();
        }
        if (n > 0.56) {
            return Blocks.ANDESITE.defaultBlockState();
        }
        if (n < 0.3) {
            return kind < 0.55 ? Blocks.ANDESITE.defaultBlockState() : Blocks.TUFF.defaultBlockState();
        }
        return Blocks.STONE.defaultBlockState();
    }

    /** Le disque du sommet : anneaux d'andésite polie et brute, bordure de pierre taillée usée. */
    private BlockState summit(int dx, int dz, int x, int z) {
        double d = Math.sqrt(dx * dx + dz * dz);
        double h = hash(x, TOP_Y, z, 9);
        if (d > SUMMIT_RADIUS - 0.8) {
            return h < 0.3 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState()
                    : h < 0.5 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState();
        }
        if (h < 0.08) {
            return Blocks.COBBLESTONE.defaultBlockState();
        }
        return ((int) d) % 2 == 0 ? Blocks.POLISHED_ANDESITE.defaultBlockState() : Blocks.ANDESITE.defaultBlockState();
    }

    private void spawnBoss(WorldGenLevel level, BoundingBox chunkBox) {
        BlockPos top = new BlockPos(base.getX(), TOP_Y + 1, base.getZ());
        if (!chunkBox.isInside(top)) {
            return; // seul le tronçon du centre fait apparaître le boss, une seule fois
        }
        Astrevore boss = ModEntities.ASTREVORE.get().create(level.getLevel());
        if (boss == null) {
            return;
        }
        boss.moveTo(top.getX() + 0.5, top.getY(), top.getZ() + 0.5, (float) (hash(top.getX(), 0, top.getZ(), 11) * 360), 0);
        level.addFreshEntityWithPassengers(boss);
    }

    /** Bruit 3D lissé (0..1) : valeurs aléatoires sur une grille de pas {@code cell}, interpolées en douceur. */
    private double noise(int x, int y, int z, int cell, int salt) {
        int gx = Math.floorDiv(x, cell), gy = Math.floorDiv(y, cell), gz = Math.floorDiv(z, cell);
        double fx = smooth((x - gx * cell) / (double) cell);
        double fy = smooth((y - gy * cell) / (double) cell);
        double fz = smooth((z - gz * cell) / (double) cell);
        double v = 0;
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 2; j++) {
                for (int k = 0; k < 2; k++) {
                    double w = (i == 0 ? 1 - fx : fx) * (j == 0 ? 1 - fy : fy) * (k == 0 ? 1 - fz : fz);
                    v += w * hash(gx + i, gy + j, gz + k, salt);
                }
            }
        }
        return v;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    /** Bruit déterministe par bloc (0..1), identique quel que soit le tronçon qui génère. */
    private double hash(int x, int y, int z, int salt) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L) ^ (salt * 0x27D4EB2F165667C5L);
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return (h >>> 11) * 0x1.0p-53;
    }
}
