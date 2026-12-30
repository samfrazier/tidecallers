package com.tidecallers;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * Shows the tide. The dial animates by itself (see the client's TideDialProperty); using the
 * clock prints an exact reading above the hotbar.
 */
public class TideClockItem extends Item {
	/** How long either side of the exact peak or trough counts as "high tide" or "low tide". */
	private static final long SLACK_TICKS = 200;

	public TideClockItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (level instanceof ServerLevel serverLevel) {
			player.sendOverlayMessage(reading(serverLevel));
		}
		return InteractionResult.SUCCESS;
	}

	/** e.g. "Rising · +1.3 blocks · high tide in 1:20 · Full moon, spring tide" */
	public static Component reading(ServerLevel anyLevel) {
		ServerLevel overworld = anyLevel.getServer().overworld();
		if (!TideManager.isTidal(anyLevel)) {
			return Component.literal("The needle drifts aimlessly. There are no tides here.").withStyle(ChatFormatting.GRAY);
		}

		TideManager tides = TideManager.INSTANCE;
		long time = overworld.getOverworldClockTime();
		double offset = tides.currentOffset(overworld);

		String trend;
		if (tides.forcedOffset() != null) {
			trend = "Held";
		} else {
			double soon = TideModel.offset(time + 20);
			trend = soon > offset ? "Rising" : "Falling";
		}

		long untilHigh = TideModel.ticksUntilHigh(time);
		long untilLow = Math.floorMod(untilHigh + (long) (TideModel.PERIOD_TICKS / 2), (long) TideModel.PERIOD_TICKS);
		boolean highNext = untilHigh <= untilLow;
		long until = highNext ? untilHigh : untilLow;

		String timing = String.format("%s tide in %d:%02d", highNext ? "high" : "low", until / 1200, (until % 1200) / 20);
		// Around the turn of the tide say so, rather than e.g. "Falling, high tide in 0:00".
		if (tides.forcedOffset() == null) {
			long period = (long) TideModel.PERIOD_TICKS;
			boolean atHigh = Math.min(untilHigh, period - untilHigh) <= SLACK_TICKS;
			boolean atLow = Math.min(untilLow, period - untilLow) <= SLACK_TICKS;
			if (atHigh || atLow) {
				trend = atHigh ? "High tide" : "Low tide";
				long next = atHigh ? untilLow : untilHigh;
				timing = String.format("%s tide in %d:%02d", atHigh ? "low" : "high", next / 1200, (next % 1200) / 20);
			}
		}

		double amplitude = TideModel.amplitude(time);
		String kind = amplitude >= 1.5 ? ", spring tide" : amplitude <= 1.0 ? ", neap tide" : "";

		MutableComponent text = Component.literal(trend).withStyle(ChatFormatting.AQUA)
			.append(Component.literal(String.format(" · %+.1f blocks · ", offset)).withStyle(ChatFormatting.WHITE))
			.append(Component.literal(timing)
				.withStyle(ChatFormatting.WHITE))
			.append(Component.literal(" · " + TideModel.moonName(time) + kind).withStyle(ChatFormatting.GRAY));
		return text;
	}
}
