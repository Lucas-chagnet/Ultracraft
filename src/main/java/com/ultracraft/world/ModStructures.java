package com.ultracraft.world;

import java.util.function.Supplier;

import com.ultracraft.Ultracraft;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Structures du mod : la pique de l'Astrévore (placement et biomes dans data/ultracraft/worldgen). */
public final class ModStructures {
    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES =
            DeferredRegister.create(Registries.STRUCTURE_TYPE, Ultracraft.MODID);
    public static final DeferredRegister<StructurePieceType> PIECE_TYPES =
            DeferredRegister.create(Registries.STRUCTURE_PIECE, Ultracraft.MODID);

    public static final Supplier<StructureType<AstrevoreSpire>> ASTREVORE_SPIRE =
            STRUCTURE_TYPES.register("astrevore_spire", () -> () -> AstrevoreSpire.CODEC);
    public static final Supplier<StructurePieceType> ASTREVORE_SPIRE_PIECE =
            PIECE_TYPES.register("astrevore_spire", () -> (StructurePieceType.ContextlessType) AstrevoreSpirePiece::new);

    private ModStructures() {
    }

    public static void register(IEventBus bus) {
        STRUCTURE_TYPES.register(bus);
        PIECE_TYPES.register(bus);
    }
}
