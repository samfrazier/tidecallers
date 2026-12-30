package com.tidecallers.client;

import com.tidecallers.TideContent;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderingRegistry;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.core.Registry;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;

public class TidecallersClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// Render tidal water exactly like vanilla water: same textures, biome tint and translucency.
		FluidRenderingRegistry.register(TideContent.TIDAL_WATER, new FluidModel.Unbaked(
			new Material(Identifier.withDefaultNamespace("block/water_still")),
			new Material(Identifier.withDefaultNamespace("block/water_flow")),
			new Material(Identifier.withDefaultNamespace("block/water_overlay")),
			BlockTintSources.water()));

		// Lets the Tide Clock's item model read the tide (assets/tidecallers/items/tide_clock.json).
		Registry.register(BuiltInClientRegistries.RANGE_SELECT_ITEM_MODEL_PROPERTY_TYPE, TideContent.id("tide_phase"), TideDialProperty.MAP_CODEC);
	}
}
