package com.tidecallers;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.FlowingFluid;

/** Everything the mod registers. The fluid comes first: the block's constructor reads it. */
public final class TideContent {
	/** Since 26.4 one fluid covers both source and flowing states. */
	public static final FlowingFluid TIDAL_WATER =
		Registry.register(BuiltInRegistries.FLUID, id("tidal_water"), new TidalWaterFluid());

	public static final Block TIDAL_WATER_BLOCK = registerBlock("tidal_water",
		key -> new TidalWaterBlock(TIDAL_WATER, BlockBehaviour.Properties.ofFullCopy(Blocks.WATER).noLootTable().setId(key)));

	public static final Item TIDE_CLOCK = registerItem("tide_clock",
		key -> new TideClockItem(new Item.Properties().stacksTo(1).setId(key)));

	private TideContent() {}

	/** Forces the static fields above to initialise during mod setup, and adds items to creative tabs. */
	public static void init() {
		ResourceKey<CreativeModeTab> tools = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("tools_and_utilities"));
		CreativeModeTabEvents.modifyOutputEvent(tools).register(output -> output.insertAfter(Items.CLOCK, TIDE_CLOCK));
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(Tidecallers.MOD_ID, path);
	}

	private static Block registerBlock(String name, java.util.function.Function<ResourceKey<Block>, Block> factory) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(key));
	}

	private static Item registerItem(String name, java.util.function.Function<ResourceKey<Item>, Item> factory) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(key));
	}

	/** LiquidBlock's constructor is protected, so we need a trivial subclass. */
	public static final class TidalWaterBlock extends LiquidBlock {
		public TidalWaterBlock(FlowingFluid fluid, BlockBehaviour.Properties properties) {
			super(fluid, properties);
		}
	}
}
