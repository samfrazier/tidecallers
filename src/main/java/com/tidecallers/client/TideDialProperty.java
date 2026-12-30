package com.tidecallers.client;

import com.mojang.serialization.MapCodec;
import com.tidecallers.TideModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemStack;

/**
 * Item model property {@code tidecallers:tide_phase}: how far through the current tide cycle we are,
 * from 0 to 1. 0 = mean level and rising, 0.25 = high, 0.5 = mean and falling, 0.75 = low.
 *
 * <p>The tide is a pure function of world time, so the client can work it out locally with no
 * networking. (It shows the natural tide; a server-side /tide force isn't reflected on the dial.)
 */
public record TideDialProperty() implements RangeSelectItemModelProperty {
	public static final MapCodec<TideDialProperty> MAP_CODEC = MapCodec.unit(new TideDialProperty());

	@Override
	public float get(ItemStack stack, ClientLevel level, ItemOwner owner, int seed) {
		if (level == null) level = Minecraft.getInstance().level;
		if (level == null) return 0f;
		long time = level.getOverworldClockTime();
		return (float) (Math.floorMod(time, (long) TideModel.PERIOD_TICKS) / TideModel.PERIOD_TICKS);
	}

	@Override
	public MapCodec<TideDialProperty> type() {
		return MAP_CODEC;
	}
}
