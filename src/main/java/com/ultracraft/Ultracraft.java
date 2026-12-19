package com.ultracraft;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

// The value here should match an entry in the META-INF/neoforge.mods.toml file
@Mod(Ultracraft.MODID)
public class Ultracraft {
    // Define mod id in a common place for everything to reference
    public static final String MODID = "ultracraft";
    // Directly reference a slf4j logger
    public static final Logger LOGGER = LogUtils.getLogger();
    // Create a Deferred Register to hold Blocks which will all be registered under the "ultracraft" namespace
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    // Create a Deferred Register to hold Items which will all be registered under the "ultracraft" namespace
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    // Create a Deferred Register to hold CreativeModeTabs which will all be registered under the "ultracraft" namespace
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    // Creates a new Block with the id "ultracraft:example_block", combining the namespace and path
    public static final DeferredBlock<Block> EXAMPLE_BLOCK = BLOCKS.registerSimpleBlock("example_block", BlockBehaviour.Properties.of().mapColor(MapColor.STONE));
    // Creates a new BlockItem with the id "ultracraft:example_block", combining the namespace and path
    public static final DeferredItem<BlockItem> EXAMPLE_BLOCK_ITEM = ITEMS.registerSimpleBlockItem("example_block", EXAMPLE_BLOCK);

    // Creates a new food item with the id "ultracraft:example_id", nutrition 1 and saturation 2
    public static final DeferredItem<Item> EXAMPLE_ITEM = ITEMS.registerSimpleItem("example_item", new Item.Properties().food(new FoodProperties.Builder()
            .alwaysEdible().nutrition(1).saturationModifier(2f).build()));

    /** Oeuf d'apparition de l'Astrévore. */
    public static final DeferredItem<net.neoforged.neoforge.common.DeferredSpawnEggItem> ASTREVORE_SPAWN_EGG = ITEMS.register("astrevore_spawn_egg",
            () -> new net.neoforged.neoforge.common.DeferredSpawnEggItem(com.ultracraft.weapon.ModEntities.ASTREVORE, 0x2E3340, 0xFF5A1F, new Item.Properties()));

    /** Écaille d'Astrévore : le butin du boss (table de loot entities/astrevore). Résiste au feu et à la lave. */
    public static final DeferredItem<Item> ASTREVORE_SCALE = ITEMS.registerSimpleItem("astrevore_scale",
            new Item.Properties().fireResistant().rarity(net.minecraft.world.item.Rarity.EPIC));

    /**
     * Griffes d'Astrévore (craft : écailles) : une griffe sur chaque main. Clic gauche : coup normal ;
     * clic droit : trois coups de griffe (animation du joueur, voir {@link com.ultracraft.combat.AstrevoreClaws}).
     */
    public static final DeferredItem<com.ultracraft.combat.AstrevoreClawsItem> ASTREVORE_CLAWS = ITEMS.register("astrevore_claws",
            () -> new com.ultracraft.combat.AstrevoreClawsItem(new Item.Properties().stacksTo(1).fireResistant()
                    .rarity(net.minecraft.world.item.Rarity.EPIC)
                    .attributes(com.ultracraft.combat.AstrevoreClawsItem.attributes())));
    /**
     * Ailes d'Astrévore (craft : écailles + élytres) : à la place du plastron, on plane comme avec des
     * élytres et les réacteurs poussent en vol. Dessinées avec les ailes du modèle du dragon.
     */
    public static final DeferredItem<com.ultracraft.combat.AstrevoreWingsItem> ASTREVORE_WINGS = ITEMS.register("astrevore_wings",
            () -> new com.ultracraft.combat.AstrevoreWingsItem(new Item.Properties().stacksTo(1).fireResistant()
                    .rarity(net.minecraft.world.item.Rarity.EPIC)
                    .attributes(com.ultracraft.combat.AstrevoreWingsItem.attributes())));

    // Creates a creative tab with the id "ultracraft:example_tab" for the example item, that is placed after the combat tab
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> EXAMPLE_TAB = CREATIVE_MODE_TABS.register("example_tab", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.ultracraft")) //The language key for the title of your CreativeModeTab
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> EXAMPLE_ITEM.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(EXAMPLE_ITEM.get());// Add the example item to the tab. For your own tabs, this method is preferred over the event
                output.accept(ASTREVORE_SCALE.get());
                output.accept(ASTREVORE_CLAWS.get());
                output.accept(ASTREVORE_WINGS.get());
            }).build());

    // The constructor for the mod class is the first code that is run when your mod is loaded.
    // FML will recognize some parameter types like IEventBus or ModContainer and pass them in automatically.
    public Ultracraft(IEventBus modEventBus, ModContainer modContainer) {
        // Register the commonSetup method for modloading
        modEventBus.addListener(this::commonSetup);

        // Register the Deferred Register to the mod event bus so blocks get registered
        BLOCKS.register(modEventBus);
        // Register the Deferred Register to the mod event bus so items get registered
        ITEMS.register(modEventBus);
        // Register the Deferred Register to the mod event bus so tabs get registered
        CREATIVE_MODE_TABS.register(modEventBus);
        // Données de transformation stockées sur le joueur
        com.ultracraft.transformation.ModAttachments.ATTACHMENT_TYPES.register(modEventBus);
        // Entités (balle du revolver)
        com.ultracraft.weapon.ModEntities.ENTITY_TYPES.register(modEventBus);
        com.ultracraft.weapon.ModParticles.PARTICLE_TYPES.register(modEventBus);
        // Structures (pique de l'Astrévore)
        com.ultracraft.world.ModStructures.register(modEventBus);

        // Register ourselves for server and other game events we are interested in.
        // Note that this is necessary if and only if we want *this* class (Ultracraft) to respond directly to events.
        // Do not add this line if there are no @SubscribeEvent-annotated functions in this class, like onServerStarting() below.
        NeoForge.EVENT_BUS.register(this);

        // Register the item to a creative tab
        modEventBus.addListener(this::addCreative);

        // Register our mod's ModConfigSpec so that FML can create and load the config file for us
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        // Some common setup code
        LOGGER.info("HELLO FROM COMMON SETUP");

        if (Config.LOG_DIRT_BLOCK.getAsBoolean()) {
            LOGGER.info("DIRT BLOCK >> {}", BuiltInRegistries.BLOCK.getKey(Blocks.DIRT));
        }

        LOGGER.info("{}{}", Config.MAGIC_NUMBER_INTRODUCTION.get(), Config.MAGIC_NUMBER.getAsInt());

        Config.ITEM_STRINGS.get().forEach((item) -> LOGGER.info("ITEM >> {}", item));
    }

    // Add the example block item to the building blocks tab
    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) {
            event.accept(EXAMPLE_BLOCK_ITEM);
        }
        if (event.getTabKey() == CreativeModeTabs.SPAWN_EGGS) {
            event.accept(ASTREVORE_SPAWN_EGG);
        }
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(ASTREVORE_SCALE);
        }
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(ASTREVORE_CLAWS);
            event.accept(ASTREVORE_WINGS);
        }
    }

    // You can use SubscribeEvent and let the Event Bus discover methods to call
    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        // Do something when the server starts
        LOGGER.info("HELLO from server starting");
    }
}
