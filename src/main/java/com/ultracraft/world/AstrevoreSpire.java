package com.ultracraft.world;

import java.util.Optional;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/**
 * Pique de l'Astrévore : une montagne en aiguille qui sort des plaines et dépasse les plus hauts pics,
 * avec au sommet une plate-forme ronde de 15 blocs de rayon où le boss attend.
 */
public class AstrevoreSpire extends Structure {
    public static final MapCodec<AstrevoreSpire> CODEC = simpleCodec(AstrevoreSpire::new);

    public AstrevoreSpire(StructureSettings settings) {
        super(settings);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        ChunkPos chunk = context.chunkPos();
        int x = chunk.getMiddleBlockX();
        int z = chunk.getMiddleBlockZ();
        int y = context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                context.heightAccessor(), context.randomState());
        if (y < context.chunkGenerator().getSeaLevel() || y > AstrevoreSpirePiece.TOP_Y - 120) {
            return Optional.empty(); // sous l'eau, ou terrain déjà trop haut pour une vraie pique
        }
        BlockPos base = new BlockPos(x, y, z);
        long seed = context.random().nextLong();
        return Optional.of(new GenerationStub(base, builder -> builder.addPiece(new AstrevoreSpirePiece(base, seed))));
    }

    @Override
    public StructureType<?> type() {
        return ModStructures.ASTREVORE_SPIRE.get();
    }
}
