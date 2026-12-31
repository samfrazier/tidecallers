package com.tidecallers;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.DoubleArgument;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/**
 * /tide              show the current tide
 * /tide force <n>    pin the tide to an offset (-2..2), for building or events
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
				.executes(TideCommand::release)));
	}

	private static int info(CommandContext<CommandSourceStack> ctx) {
		ServerLevel level = ctx.getSource().getServer().overworld();
		TideManager tides = TideManager.INSTANCE;
		long time = level.getOverworldClockTime();
		double offset = tides.currentOffset(level);
		long untilHigh = TideModel.ticksUntilHigh(time);
		String held = tides.forcedOffset() != null ? " (held by /tide force)" : "";
		ctx.getSource().sendSuccess(() -> Component.literal(String.format(
			"Tide: %+.2f blocks%s%n%s, tidal range ±%.2f%nNext high tide in %d:%02d",
			offset, held, TideModel.moonName(time), TideModel.amplitude(time),
			untilHigh / 1200, (untilHigh % 1200) / 20)), false);
		return 1;
	}

	private static int force(CommandContext<CommandSourceStack> ctx, double offset) {
		TideManager.INSTANCE.setForcedOffset(offset);
		ctx.getSource().sendSuccess(() -> Component.literal(String.format("Tide held at %+.2f blocks", offset)), true);
		return 1;
	}

	private static int release(CommandContext<CommandSourceStack> ctx) {
		TideManager.INSTANCE.setForcedOffset(null);
		ctx.getSource().sendSuccess(() -> Component.literal("Tide released; following the moon again"), true);
		return 1;
	}
}
