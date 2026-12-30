package com.tidecallers;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/**
 * /tide              show the current tide
 * /tide force <n>    pin the tide to an offset (-2..2) for testing
 * /tide release      go back to the natural tide
 */
public final class TideCommand {
	private TideCommand() {}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("tide")
			.executes(TideCommand::info)
			.then(Commands.literal("force")
				.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
				.then(Commands.argument("offset", DoubleArgument.doubleArg(-TideModel.MAX_SHIFT, TideModel.MAX_SHIFT))
					.executes(ctx -> force(ctx, DoubleArgument.getDouble(ctx, "offset")))))
			.then(Commands.literal("release")
				.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
				.executes(TideCommand::release))
			.then(Commands.literal("scan")
				.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
				.then(Commands.argument("x", IntegerArgument.integer())
					.then(Commands.argument("z", IntegerArgument.integer())
						.then(Commands.argument("radius", IntegerArgument.integer(1, 64))
							.executes(ctx -> scan(ctx,
								IntegerArgument.getInteger(ctx, "x"),
								IntegerArgument.getInteger(ctx, "z"),
								IntegerArgument.getInteger(ctx, "radius"))))))));
	}

	/** Debug: count water blocks per Y level around sea level in a square area (loaded chunks only). */
	private static int scan(CommandContext<CommandSourceStack> ctx, int cx, int cz, int radius) {
		ServerLevel level = ctx.getSource().getServer().overworld();
		int sea = level.getSeaLevel();
		StringBuilder out = new StringBuilder(String.format("Water around %d,%d (r=%d):", cx, cz, radius));
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int y = sea + TideModel.MAX_SHIFT + 1; y >= sea - TideModel.MAX_SHIFT - 2; y--) {
			int water = 0, air = 0;
			for (int x = cx - radius; x <= cx + radius; x++) {
				for (int z = cz - radius; z <= cz + radius; z++) {
					if (!level.hasChunkAt(p.set(x, y, z))) continue;
					BlockState s = level.getBlockState(p);
					if (s.getFluidState().is(FluidTags.WATER)) water++;
					else if (s.isAir()) air++;
				}
			}
			out.append(String.format("%n  y=%d: %d water, %d air", y, water, air));
		}
		ctx.getSource().sendSuccess(() -> Component.literal(out.toString()), false);
		return 1;
	}

	private static int info(CommandContext<CommandSourceStack> ctx) {
		ServerLevel level = ctx.getSource().getServer().overworld();
		TideManager tides = TideManager.INSTANCE;
		long time = level.getOverworldClockTime();
		double offset = tides.currentOffset(level);
		int fill = tides.currentFill(level);
		int shift = fill - level.getSeaLevel();
		long untilHigh = TideModel.ticksUntilHigh(time);

		String forced = tides.forcedOffset() != null ? " (forced)" : "";
		ctx.getSource().sendSuccess(() -> Component.literal(String.format(
			"Tide: %+.2f blocks%s, water surface %+d (fill y<%d)%n"
				+ "%s, tidal range ±%.2f%n"
				+ "Next high tide in %d:%02d%n"
				+ "Coastal chunks: %d tracked, %d still moving",
			offset, forced, shift, fill,
			TideModel.moonName(time), TideModel.amplitude(time),
			untilHigh / 1200, (untilHigh % 1200) / 20,
			tides.trackedChunks(), tides.unsettledChunks(level))), false);
		return 1;
	}

	private static int force(CommandContext<CommandSourceStack> ctx, double offset) {
		TideManager.INSTANCE.setForcedOffset(offset);
		ctx.getSource().sendSuccess(() -> Component.literal(String.format("Tide forced to %+.2f blocks", offset)), true);
		return 1;
	}

	private static int release(CommandContext<CommandSourceStack> ctx) {
		TideManager.INSTANCE.setForcedOffset(null);
		ctx.getSource().sendSuccess(() -> Component.literal("Tide released; following the moon again"), true);
		return 1;
	}
}
