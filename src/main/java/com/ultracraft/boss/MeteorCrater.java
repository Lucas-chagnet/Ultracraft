package com.ultracraft.boss;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.ultracraft.Ultracraft;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Cratère d'une grosse météorite : une sphère de blocs creusée tranche par tranche sur plusieurs ticks
 * (trop de blocs pour une seule explosion). Le fond et les bords sont brûlés : magma, roche noire et feu.
 */
@EventBusSubscriber(modid = Ultracraft.MODID)
public final class MeteorCrater {
    /** Tranches horizontales creusées par tick (plus = plus rapide, mais plus lourd). */
    private static final int SLICES_PER_TICK = 3;
    /** Bord irrégulier : variation du rayon (fraction). */
    private static final double ROUGHNESS = 0.12;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static final List<Job> JOBS = new ArrayList<>();

    private MeteorCrater() {
    }

    private static final class Job {
        final ServerLevel level;
        final Vec3 center;
        final int radius;
        int dy;

        Job(ServerLevel level, Vec3 center, int radius) {
            this.level = level;
            this.center = center;
            this.radius = radius;
            this.dy = radius; // du haut vers le bas
        }
    }

    public static void dig(ServerLevel level, Vec3 center, int radius) {
        if (radius >= 2) {
            JOBS.add(new Job(level, center, radius));
        }
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (JOBS.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Iterator<Job> it = JOBS.iterator();
        while (it.hasNext()) {
            Job job = it.next();
            if (job.level != level) {
                continue;
            }
            for (int i = 0; i < SLICES_PER_TICK && job.dy >= -job.radius; i++, job.dy--) {
                slice(job, job.dy);
            }
            if (job.dy < -job.radius) {
                it.remove();
            }
        }
    }

    private static void slice(Job job, int dy) {
        ServerLevel level = job.level;
        RandomSource random = level.random;
        int r = job.radius;
        int cx = (int) Math.floor(job.center.x), cy = (int) Math.floor(job.center.y), cz = (int) Math.floor(job.center.z);
        int y = cy + dy;
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) {
            return;
        }
        double sliceR = Math.sqrt(Math.max(0, (double) r * r - (double) dy * dy));
        int ir = (int) Math.ceil(sliceR * (1 + ROUGHNESS));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -ir; dx <= ir; dx++) {
            for (int dz = -ir; dz <= ir; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz + (double) dy * dy);
                // bord irrégulier, fixe pour une position donnée
                double noise = 1 + ROUGHNESS * Math.sin(dx * 0.7 + dz * 1.3) * Math.cos(dz * 0.9 - dy * 1.1);
                double edge = r * noise;
                if (d > edge + 1.5) {
                    continue;
                }
                pos.set(cx + dx, y, cz + dz);
                BlockState state = level.getBlockState(pos);
                if (state.isAir() || state.getDestroySpeed(level, pos) < 0) {
                    continue; // vide, ou incassable (bedrock)
                }
                if (d <= edge) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
                } else if (dy < 0 && state.isSolid()) {
                    // paroi : roche brûlée, avec du magma par endroits
                    float roll = random.nextFloat();
                    level.setBlock(pos, roll < 0.25F ? Blocks.MAGMA_BLOCK.defaultBlockState()
                            : roll < 0.7F ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.BASALT.defaultBlockState(), FLAGS);
                    BlockPos above = pos.above();
                    if (random.nextFloat() < 0.06F && level.getBlockState(above).isAir()) {
                        level.setBlock(above, Blocks.FIRE.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }
        }
    }
}
