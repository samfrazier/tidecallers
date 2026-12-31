package com.tidecallers.test;

import com.tidecallers.TideContent;
import com.tidecallers.TideManager;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Plays through the mod in a real client, logging a RESULT line per check and saving screenshots. */
public class TidePlaytest implements FabricClientGameTest {
	private ClientGameTestContext ctx;
	private TestSingleplayerContext world;
	private final List<String> failures = new ArrayList<>();
	/** The coast at rest, set when the world was closed with the tide out. */
	private List<BlockState> quitAtLowTide;

	@Override
	public void runTest(ClientGameTestContext context) {
		ctx = context;
		ctx.runOnClient(mc -> mc.options.renderDistance().set(8));
		try (TestSingleplayerContext w = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
			s.setSeed("tidecallers");
			s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			s.setAllowCommands(true);
		}).create()) {
			world = w;
			play();
		}
		if (quitAtLowTide != null) {
			// Reopened, the world follows the natural tide, which is at rest at this time of day.
			try (TestSingleplayerContext w = world.getWorldSave().open()) {
				world = w;
				ctx.waitTicks(100);
				chunks();
				tide(0);
				List<BlockState> now = band();
				int diff = 0;
				String first = "";
				for (int i = 0; i < now.size(); i++) if (now.get(i) != quitAtLowTide.get(i) && diff++ == 0) first = quitAtLowTide.get(i) + " -> " + now.get(i);
				check("coast and plants return after quitting at low tide", diff == 0, diff + " different " + first);
			}
		}
		System.out.println("RESULT SUMMARY " + failures.size() + " failed " + failures);
		if (!failures.isEmpty()) throw new AssertionError("Failed: " + failures);
	}

	private void play() {
		cmd("gamerule send_command_feedback false");
		cmd("gamerule advance_time false");
		cmd("gamerule advance_weather false");
		cmd("gamerule spawn_mobs false");
		cmd("time set 6000");
		cmd("gamemode spectator @a");
		cmd("tp @a 192 80 96 0 40");
		ctx.waitTicks(200);
		chunks();
		tide(0);

		if ("gallery".equals(System.getenv("TIDE_PART"))) {
			gallery();
			return;
		}
		if (part("coast")) coast();
		if (part("builds") || part("swim") || part("clock")) {
			BlockPos c = findPad();
			buildPad(c);
			if (part("builds")) builds(c);
			if (part("swim")) swimAndRide(c);
			if (part("clock")) clock(c);
		}
		if (part("plants")) plantsFollowTide(); // last, as it ends by closing the world at low tide
	}

	/** TIDE_PART=coast,plants,builds,swim,clock runs only those parts; unset runs everything. */
	private static boolean part(String name) {
		String only = System.getenv("TIDE_PART");
		return only == null || List.of(only.split(",")).contains(name);
	}

	/** Scenic shots for the CurseForge page. Only runs with TIDE_PART=gallery. */
	private void gallery() {
		// Resize the window itself, so the hotbar, text and edge shading are laid out for the full picture.
		ctx.getInput().resizeWindow(1920, 1080);
		ctx.runOnClient(mc -> {
			mc.options.renderDistance().set(12);
			mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.FANCY);
		});
		int[][] cams = {{197, 72, 165, 180, 22}, {225, 74, 165, 145, 24}, {197, 74, 109, 0, 28}};
		String[] names = {"sandbar", "beach", "inlet"};
		for (int t : new int[] {2, -2}) {
			cmd("time set " + (t > 0 ? 3000 : 9000));
			for (int i = 0; i < cams.length; i++) {
				cmd(String.format("tp @a %d %d %d %d %d", cams[i][0], cams[i][1], cams[i][2], cams[i][3], cams[i][4]));
				if (i == 0) ctx.waitTicks(100);
				tide(t);
				chunks();
				shot(names[i] + (t > 0 ? "-high-tide" : "-low-tide"));
			}
		}
		info("water left at low tide, by block: " + world.getServer().computeOnServer(s -> {
			java.util.Map<String, Integer> n = new java.util.TreeMap<>();
			for (BlockPos p : BlockPos.betweenClosed(150, 61, 100, 240, 62, 175)) {
				BlockState b = s.overworld().getBlockState(p);
				if (b.getFluidState().is(FluidTags.WATER)) n.merge(b.getBlock().toString(), 1, Integer::sum);
			}
			return n.toString();
		}));

		// The rest use the natural tide for the time of day.
		cmd("tide release");
		cmd("time set 12600");
		cmd("tp @a 226 71 150 95 12");
		ctx.waitTicks(200);
		chunks();
		shot("sunset");

		// The Tide Clock in hand.
		cmd("time set 1500");
		cmd("setblock 197 66 128 barrier");
		cmd("gamemode creative @a");
		cmd("item replace entity @a weapon.mainhand with tidecallers:tide_clock");
		cmd("tp @a 197.5 67 128.5 0 10");
		ctx.waitTicks(300); // let the tide settle and any pop-ups fade
		ctx.getInput().pressKey(o -> o.keyUse);
		ctx.waitTicks(10);
		shot("tide-clock");
	}

	/** How the coast looks at each level. */
	private void coast() {
		int[] rest = count();
		for (int level : new int[] {0, 2, -2}) {
			tide(level);
			String n = level == 0 ? "rest" : level > 0 ? "high" : "low";
			view(n + "-south", 192, 80, 80, 0, 35);
			view(n + "-north", 192, 80, 112, 180, 35);
			view(n + "-far", 192, 95, 60, 0, 30);
			info(n + " water per layer y60..65: " + java.util.Arrays.toString(count()) + " plants: " + plants());
			if (level != 0) oddColumns(n, level);
		}
		tide(0);
		check("beach returns to its starting water", java.util.Arrays.equals(rest, count()), java.util.Arrays.toString(count()));

	}

	/** Sea plants go with the falling tide and come back exactly as they were. */
	private void plantsFollowTide() {
		cmd("gamerule random_tick_speed 0"); // so nothing grows between the before and after pictures
		cmd("tp @a 197 80 138 0 40");
		ctx.waitTicks(100);
		chunks();
		tide(0);
		BlockPos c = world.getServer().computeOnServer(s -> {
			for (BlockPos p : BlockPos.betweenClosed(170, 62, 125, 225, 62, 165)) {
				boolean open = true;
				for (BlockPos q : BlockPos.betweenClosed(p.offset(-4, -3, -2), p.offset(4, 0, 2))) open &= s.overworld().getBlockState(q).is(Blocks.WATER);
				if (open) return p.immutable();
			}
			throw new AssertionError("no open water for the plant bed");
		});
		int x = c.getX(), z = c.getZ();
		info("plant bed " + c.toShortString());
		cmd(String.format("fill %d 58 %d %d 58 %d sandstone", x - 4, z - 2, x + 4, z + 2));
		cmd(String.format("fill %d 59 %d %d 60 %d sandstone", x - 4, z, x - 2, z));
		cmd(String.format("setblock %d 61 %d sandstone", x - 4, z));
		cmd(String.format("setblock %d 62 %d seagrass", x - 4, z)); // short, in the top layer
		cmd(String.format("setblock %d 61 %d tall_seagrass[half=lower] strict", x - 2, z));
		cmd(String.format("setblock %d 62 %d tall_seagrass[half=upper] strict", x - 2, z));
		for (int k : new int[] {0, 2}) { // two kelps, one of which gets cut at low tide
			cmd(String.format("fill %d 59 %d %d 61 %d kelp_plant strict", x + k, z, x + k, z));
			cmd(String.format("setblock %d 62 %d kelp[age=7] strict", x + k, z));
		}
		cmd(String.format("setblock %d 58 %d soul_sand", x + 4, z));
		cmd(String.format("fill %d 59 %d %d 62 %d bubble_column[drag=false] strict", x + 4, z, x + 4, z));
		ctx.waitTicks(40);
		view("plants-rest", x, 68, z - 7, 0, 45);
		List<BlockState> before = band();
		check("test plants stand before the tide", plantsAt(c, 62) == 5, plantsAt(c, 62) + " in the top layer");

		tide(-1);
		check("tide -1 takes the top layer of plants", plantsAt(c, 62) == 0 && !water(x, 62, z), "" + plantsAt(c, 62));
		check("cut plants become whole shorter ones", block(x - 2, 61, z).is(Blocks.SEAGRASS)
			&& block(x, 61, z).is(Blocks.KELP) && block(x, 60, z).is(Blocks.KELP_PLANT), block(x - 2, 61, z) + " " + block(x, 61, z));
		cmd("gamerule random_tick_speed 300"); // provoke anything that would break or regrow
		ctx.waitTicks(40);
		cmd("gamerule random_tick_speed 0");
		check("short kelp stays under water", block(x, 62, z).isAir() && block(x, 61, z).is(Blocks.KELP), "" + block(x, 62, z));
		tide(0);
		check("plants return after tide -1", plantsAt(c, 62) == 5, "" + plantsAt(c, 62));

		// Start again from the original picture, as the fast ticks may have grown land plants.
		before = band();
		tide(-2);
		view("plants-low", x, 68, z - 7, 0, 45);
		check("tide -2 leaves no plants in the drained layers", plantsAt(c, 62) + plantsAt(c, 61) == 0, plantsAt(c, 62) + "+" + plantsAt(c, 61));
		info("wet blocks left at low tide: " + leftovers());
		boolean saved = world.getServer().computeOnServer(s -> {
			var d = s.overworld().getChunkAt(c).getAttached(com.tidecallers.Tidecallers.TIDE_DATA);
			var ops = net.minecraft.nbt.NbtOps.INSTANCE;
			var copy = com.tidecallers.TideChunkData.CODEC.parse(ops, com.tidecallers.TideChunkData.CODEC.encodeStart(ops, d).getOrThrow()).getOrThrow();
			return !d.plants.isEmpty() && copy.plants.equals(d.plants) && copy.drained.equals(d.drained);
		});
		check("remembered plants survive saving", saved, "");
		tide(-1);
		tide(0);
		List<BlockState> after = band();
		int diff = 0;
		String first = "";
		for (int i = 0; i < before.size(); i++) if (before.get(i) != after.get(i) && diff++ == 0) first = before.get(i) + " -> " + after.get(i);
		check("whole coast is block for block as before", diff == 0, diff + " different " + first);
		view("plants-after", x, 68, z - 7, 0, 45);

		tide(-2);
		cmd(String.format("fill %d 59 %d %d 60 %d water strict", x + 2, z, x + 2, z));
		tide(0);
		check("kelp cut at low tide does not come back", block(x + 2, 61, z).is(Blocks.WATER) && block(x + 2, 62, z).is(Blocks.WATER), block(x + 2, 61, z) + " " + block(x + 2, 62, z));

		cmd("time set 6000");
		quitAtLowTide = band();
		tide(-2);
		check("plants are away when the world closes", plantsAt(c, 62) + plantsAt(c, 61) == 0, "");
	}

	/** Sea plants and bubble columns in one layer of the plant bed. */
	private int plantsAt(BlockPos c, int y) {
		int n = 0;
		for (int dx = -4; dx <= 4; dx++) {
			BlockState b = block(c.getX() + dx, y, c.getZ());
			if (b.is(Blocks.SEAGRASS) || b.is(Blocks.TALL_SEAGRASS) || b.is(Blocks.KELP) || b.is(Blocks.KELP_PLANT) || b.is(Blocks.BUBBLE_COLUMN)) n++;
		}
		return n;
	}

	private List<BlockState> band() {
		return world.getServer().computeOnServer(s -> {
			List<BlockState> out = new ArrayList<>();
			for (BlockPos p : BlockPos.betweenClosed(150, 58, 100, 240, 66, 175)) out.add(s.overworld().getBlockState(p));
			return out;
		});
	}

	/** Every wet block still in the two drained layers, with what is above it. */
	private String leftovers() {
		return world.getServer().computeOnServer(s -> {
			StringBuilder out = new StringBuilder();
			for (BlockPos p : BlockPos.betweenClosed(150, 61, 100, 240, 62, 175)) {
				BlockState b = s.overworld().getBlockState(p);
				if (b.getFluidState().is(FluidTags.WATER)) out.append("\n    ").append(p.toShortString()).append(' ').append(b)
					.append(" above ").append(s.overworld().getBlockState(p.above()));
			}
			return out.toString();
		});
	}

	/** A flat test beach, 25x11, on real beach/ocean biome. */
	private void buildPad(BlockPos c) {
		info("test pad centre " + c.toShortString());
		int x = c.getX(), z = c.getZ();
		cmd(String.format("fill %d 56 %d %d 62 %d sandstone", x - 12, z - 5, x + 12, z + 5));
		cmd(String.format("fill %d 63 %d %d 72 %d air", x - 12, z - 5, x + 12, z + 5));
	}

	/** What the tide does to things a player built. */
	private void builds(BlockPos c) {
		int x = c.getX(), z = c.getZ();
		// player's pool, sealed room, room with a doorway, loose items at the waterline
		cmd(String.format("fill %d 62 %d %d 62 %d water", x - 11, z - 1, x - 9, z + 1));
		cmd(String.format("fill %d 62 %d %d 66 %d stone_bricks hollow", x - 6, z - 2, x - 2, z + 2));
		cmd(String.format("fill %d 62 %d %d 66 %d stone_bricks hollow", x, z - 2, x + 4, z + 2));
		cmd(String.format("fill %d 63 %d %d 64 %d air", x + 2, z - 2, x + 2, z - 2));
		cmd(String.format("setblock %d 63 %d torch", x + 7, z));
		cmd(String.format("setblock %d 63 %d oak_slab", x + 9, z));
		cmd(String.format("setblock %d 63 %d redstone_wire", x + 11, z));
		ctx.waitTicks(20);
		String view = "tp @a " + x + " 74 " + (z - 14) + " 0 42";
		builds(c, "rest", view);
		boolean poolBefore = water(x - 10, 62, z);
		tide(2);
		builds(c, "high", view);
		check("sealed room stays dry at high tide", !water(x - 4, 63, z) && !water(x - 4, 64, z), "");
		info("room with doorway floods at high tide: " + water(x + 2, 63, z));
		check("walls untouched by high tide", block(x - 6, 63, z).is(Blocks.STONE_BRICKS), "");
		check("torch, slab and redstone survive high tide", block(x + 7, 63, z).is(Blocks.TORCH)
			&& block(x + 9, 63, z).is(Blocks.OAK_SLAB) && block(x + 11, 63, z).is(Blocks.REDSTONE_WIRE), "");
		tide(-2);
		builds(c, "low", view);
		check("player pool stays full at low tide", poolBefore && water(x - 10, 62, z), "before=" + poolBefore);
		// Dig the pool open to the sea: now it should drain and refill with the tide.
		tide(0);
		cmd(String.format("fill %d 62 %d %d 62 %d water", x - 13, z, x - 12, z));
		boolean open = false;
		for (int i = 13; i < 25 && !open; i++) { open = water(x - i, 62, z); if (!open) cmd(String.format("fill %d 62 %d %d 64 %d air", x - i, z, x - i, z)); if (!open) cmd(String.format("setblock %d 62 %d water", x - i, z)); }
		tide(-2);
		info("pool opened to the sea still full at low tide=" + water(x - 10, 62, z));
		tide(0);
		builds(c, "after", view);
		check("player pool is full again after low tide", water(x - 10, 62, z), "");
		check("doorway room is dry again", !water(x + 2, 63, z), "");

	}

	private void swimAndRide(BlockPos c) {
		int x = c.getX(), z = c.getZ();
		int sx = x + 8, sz = z - 4;
		tide(2);
		cmd("gamemode survival @a");
		swim("tidal water", sx, sz);
		// Same steps in ordinary water, so a failure can be pinned on the mod or on the test.
		for (int y = 63; y <= 64; y++) cmd(String.format("fill %d %d %d %d %d %d water replace tidecallers:tidal_water", sx - 8, y, sz - 1, sx + 2, y, sz + 1));
		swim("plain water", sx, sz);
		for (int y = 63; y <= 64; y++) cmd(String.format("fill %d %d %d %d %d %d tidecallers:tidal_water replace water", sx - 8, y, sz - 1, sx + 2, y, sz + 1));

		// --- bucket: stand on a pillar and scoop the surface
		cmd("gamemode survival @a");
		cmd(String.format("setblock %d 63 %d stone", sx, sz));
		cmd(String.format("setblock %d 64 %d stone", sx, sz));
		cmd("clear @a");
		cmd("item replace entity @a weapon.mainhand with bucket");
		cmd(String.format("tp @a %d.5 65 %d.5 90 60", sx, sz));
		ctx.waitTicks(20);
		int tidalBefore = tidalNear(sx, sz);
		ctx.getInput().pressKey(o -> o.keyUse);
		ctx.waitTicks(10);
		boolean full = ctx.computeOnClient(mc -> mc.player.getMainHandItem().is(Items.WATER_BUCKET));
		check("bucket fills from tidal water", full, "tidal blocks nearby " + tidalBefore + " -> " + tidalNear(sx, sz));
		shot("bucket-filled");
		ctx.getInput().pressKey(o -> o.keyUse);
		ctx.waitTicks(20);
		check("bucket empties again", ctx.computeOnClient(mc -> mc.player.getMainHandItem().is(Items.BUCKET)), "");
		info("after emptying bucket, tidal blocks nearby " + tidalNear(sx, sz));

		// --- fishing
		cmd("clear @a");
		cmd("item replace entity @a weapon.mainhand with fishing_rod[enchantments={\"minecraft:lure\":3}]");
		cmd(String.format("tp @a %d.5 65 %d.5 90 50", sx, sz));
		ctx.waitTicks(20);
		ctx.getInput().pressKey(o -> o.keyUse);
		ctx.waitTicks(40);
		Boolean bobbing = world.getServer().computeOnServer(s -> {
			var hook = s.getPlayerList().getPlayers().get(0).fishing;
			return hook == null ? null : hook.level().getFluidState(hook.blockPosition()).is(FluidTags.WATER)
				|| hook.level().getFluidState(hook.blockPosition().below()).is(FluidTags.WATER);
		});
		check("fishing bobber lands in water", Boolean.TRUE.equals(bobbing), "" + bobbing);
		if (Boolean.TRUE.equals(bobbing)) {
			boolean bite = false;
			for (int i = 0; i < 1200 && !bite; i++) {
				ctx.waitTick();
				bite = nibble();
			}
			shot("fishing-bite");
			ctx.getInput().pressKey(o -> o.keyUse);
			ctx.waitTicks(40);
			int items = ctx.computeOnClient(mc -> {
				int n = 0;
				for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) if (!mc.player.getInventory().getItem(i).isEmpty()) n++;
				return n;
			});
			check("fishing gets a bite and a catch", bite && items > 1, "bite=" + bite + " items=" + items);
		}

		// --- boat
		cmd("clear @a");
		cmd("item replace entity @a weapon.mainhand with oak_boat");
		cmd(String.format("tp @a %d.5 65 %d.5 90 50", sx, sz));
		ctx.waitTicks(20);
		ctx.getInput().pressKey(o -> o.keyUse);
		ctx.waitTicks(60);
		Double boatY = boat(c, false);
		check("boat can be placed and floats", boatY != null && boatY > 64.3 && boatY < 65.3, "y=" + boatY);
		cmd(String.format("ride @p mount @e[type=oak_boat,limit=1,sort=nearest,x=%d,y=65,z=%d]", sx, sz));
		ctx.waitTicks(20);
		shot("boat");
		Double bx = boat(c, true);
		ctx.getInput().holdKeyFor(o -> o.keyUp, 20);
		Double bx2 = boat(c, true);
		check("boat can be rowed", bx != null && bx2 != null && Math.abs(bx - bx2) > 1, bx + " -> " + bx2);
		tide(-2);
		ctx.waitTicks(40);
		info("boat after the tide went out y=" + boat(c, false));
		shot("boat-aground");
		cmd("ride @p dismount");
		cmd("kill @e[type=oak_boat]");
		tide(0);
		int[] end = count();
		info("water per layer after everything " + java.util.Arrays.toString(end));

	}

	private void clock(BlockPos c) {
		int x = c.getX(), z = c.getZ();
		cmd("tide release");
		cmd("gamemode creative @a");
		cmd("clear @a");
		cmd("item replace entity @a weapon.mainhand with tidecallers:tide_clock");
		cmd(String.format("tp @a %d.5 75 %d.5 0 0", x, z));
		cmd(String.format("setblock %d 74 %d stone", x, z));
		int[] times = {0, 3000, 6000, 9000};
		String[] names = {"mean-rising", "high", "mean-falling", "low"};
		for (int i = 0; i < 4; i++) {
			cmd("time set " + times[i]);
			ctx.waitTicks(3);
			world.getServer().waitFor(s -> TideManager.INSTANCE.unsettledChunks(s.overworld()) == 0, 2400);
			ctx.waitTicks(20);
			ctx.getInput().pressKey(o -> o.keyUse);
			ctx.waitTicks(6);
			shot("clock-" + names[i]);
			String reading = world.getServer().computeOnServer(s -> com.tidecallers.TideClockItem.reading(s.overworld()).getString());
			String[] expect = {"Rising", "High tide", "Falling", "Low tide"};
			check("clock says " + expect[i].toLowerCase(), reading.startsWith(expect[i]) && !reading.contains("in 0:00"), reading);
		}
		var dispatcher = new com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack>();
		com.tidecallers.TideCommand.register(dispatcher);
		String commands = new java.util.TreeSet<>(dispatcher.getRoot().getChild("tide").getChildren().stream().map(n -> n.getName()).toList()).toString();
		check("only force and release sit under /tide", commands.equals("[force, release]"), commands);
		boolean crafts = world.getServer().computeOnServer(s -> {
			ItemStack a = ItemStack.EMPTY, cu = new ItemStack(Items.COPPER_INGOT), pr = new ItemStack(Items.PRISMARINE_CRYSTALS);
			CraftingInput in = CraftingInput.of(3, 3, List.of(a, cu, a, cu, pr, cu, a, cu, a));
			return s.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, in, s.overworld())
				.map(r -> r.value().assemble(in).is(TideContent.TIDE_CLOCK)).orElse(false);
		});
		check("crafting grid makes a Tide Clock", crafts, "");
	}

	private void swim(String kind, int sx, int sz) {
		String at = String.format("tp @a %d.5 63 %d.5 90 0", sx, sz);
		cmd(at);
		ctx.waitTicks(40);
		check(kind + ": player is in water, head under", client(p -> p.isInWater() && p.isUnderWater()),
			"y=" + ctx.computeOnClient(mc -> mc.player.getY()) + " in=" + client(p -> p.isInWater()) + " under=" + client(p -> p.isUnderWater()));
		shot(kind.replace(' ', '-') + "-under");
		ctx.getInput().holdKeyFor(o -> o.keyJump, 30);
		double topY = ctx.computeOnClient(mc -> mc.player.getY());
		check(kind + ": holding jump floats the player up", topY > 63.6, "y=" + topY);
		cmd(at);
		ctx.waitTicks(30);
		double x0 = ctx.computeOnClient(mc -> mc.player.getX());
		ctx.getInput().holdKey(o -> o.keyUp);
		ctx.waitTicks(3);
		ctx.getInput().holdKey(o -> o.keySprint);
		boolean swam = false;
		for (int i = 0; i < 25; i++) { ctx.waitTick(); swam |= client(p -> p.isSwimming()); }
		ctx.getInput().releaseKey(o -> o.keySprint);
		ctx.getInput().releaseKey(o -> o.keyUp);
		double moved = Math.abs(ctx.computeOnClient(mc -> mc.player.getX()) - x0);
		check(kind + ": sprint-swimming", swam, "moved=" + moved);
		cmd("effect give @a instant_health 1 10");
		cmd(String.format("tp @a %d.5 70 %d.5 90 0", sx, sz));
		ctx.waitTicks(50);
		float health = ctx.computeOnClient(mc -> mc.player.getHealth());
		check(kind + ": falling in does no damage", health >= 20f, "health=" + health);
	}

	// ------------------------------------------------------------ helpers

	private interface PlayerTest { boolean test(net.minecraft.client.player.LocalPlayer p); }

	private boolean client(PlayerTest t) { return ctx.computeOnClient(mc -> t.test(mc.player)); }

	private void cmd(String c) { world.getServer().runCommand(c); }

	private void info(String s) { System.out.println("RESULT info  " + s); }

	private void check(String name, boolean ok, String detail) {
		System.out.println("RESULT " + (ok ? "PASS  " : "FAIL  ") + name + (detail.isEmpty() ? "" : "  [" + detail + "]"));
		if (!ok) { failures.add(name); shot("FAIL-" + name.replaceAll("[^a-z0-9]+", "-")); }
	}

	private void chunks() {
		// Not waitForChunksDownload(): it never finishes when the view distance is changed.
		ctx.waitTicks(20);
		world.getConnection().waitForChunksRender(false);
	}

	private void shot(String name) { ctx.takeScreenshot(name); }

	private void view(String name, int x, int y, int z, int yaw, int pitch) {
		cmd(String.format("tp @a %d %d %d %d %d", x, y, z, yaw, pitch));
		chunks();
		shot(name);
	}

	private void builds(BlockPos c, String name, String tp) {
		cmd("gamemode spectator @a");
		cmd(tp);
		chunks();
		shot("builds-" + name);
	}

	/** Forces the tide and waits for every loaded coastal chunk to finish. */
	private void tide(int offset) {
		cmd("tide force " + offset);
		ctx.waitTicks(3);
		world.getServer().waitFor(s -> TideManager.INSTANCE.unsettledChunks(s.overworld()) == 0, 2400);
		ctx.waitTicks(5);
	}

	private BlockState block(int x, int y, int z) {
		return world.getServer().computeOnServer(s -> s.overworld().getBlockState(new BlockPos(x, y, z)));
	}

	private boolean water(int x, int y, int z) { return block(x, y, z).getFluidState().is(FluidTags.WATER); }

	/** True while a fish is on the player's hook. */
	private boolean nibble() {
		return world.getServer().computeOnServer(s -> {
			var hook = s.getPlayerList().getPlayers().get(0).fishing;
			try {
				var f = net.minecraft.world.entity.projectile.FishingHook.class.getDeclaredField("nibble");
				f.setAccessible(true);
				return hook != null && f.getInt(hook) > 0;
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	private int[] count() {
		return world.getServer().computeOnServer(s -> {
			int[] n = new int[6];
			for (int y = 60; y <= 65; y++)
				for (int x = 152; x <= 232; x++)
					for (int z = 56; z <= 136; z++)
						if (s.overworld().getFluidState(new BlockPos(x, y, z)).is(FluidTags.WATER)) n[y - 60]++;
			return n;
		});
	}

	/** Finds columns that didn't follow the tide although a neighbour did: pits at high tide, raised cubes at low tide. */
	private void oddColumns(String name, int level) {
		int y = level > 0 ? 63 : 62;
		java.util.Map<String, Integer> byCause = new java.util.TreeMap<>();
		BlockPos example = world.getServer().computeOnServer(s -> {
			ServerLevel l = s.overworld();
			BlockPos found = null;
			for (int x = 152; x <= 232; x++)
				for (int z = 56; z <= 136; z++) {
					BlockPos p = new BlockPos(x, y, z);
					boolean wet = l.getFluidState(p).is(FluidTags.WATER);
					boolean odd = level > 0 ? l.getBlockState(p).isAir() : wet;
					if (!odd) continue;
					boolean besideTide = false;
					for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
						BlockPos q = p.relative(d);
						besideTide |= level > 0 ? l.getFluidState(q).is(FluidTags.WATER) : l.getBlockState(q).isAir();
					}
					if (!besideTide) continue;
					Holder<Biome> b = l.getBiome(new BlockPos(x, 63, z));
					boolean tidal = b.is(BiomeTags.IS_BEACH) || b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_RIVER);
					String cause = (tidal ? "tidal biome " : "non-tidal biome ") + b.getRegisteredName() + ", below " + l.getBlockState(p.below()).getBlock()
						+ (wet && l.getBlockState(p).is(Blocks.WATER) ? "" : ", block " + l.getBlockState(p).getBlock());
					byCause.merge(cause, 1, Integer::sum);
					if (!tidal && l.getFluidState(new BlockPos(x, 62, z)).is(FluidTags.WATER)) found = p;
				}
			return found;
		});
		int ledges = byCause.entrySet().stream().filter(e -> e.getKey().contains("below Block{minecraft:water}")).mapToInt(java.util.Map.Entry::getValue).sum();
		check("no ledges in the sea at " + name + " tide", ledges == 0, "ledges=" + ledges + " land edges=" + (byCause.values().stream().mapToInt(Integer::intValue).sum() - ledges) + " " + byCause);
		if (example != null) view(name + "-odd-closeup", example.getX(), 70, example.getZ() - 8, 0, 40);
	}

	private int plants() {
		return world.getServer().computeOnServer(s -> {
			int n = 0;
			for (int y = 58; y <= 62; y++)
				for (int x = 152; x <= 232; x++)
					for (int z = 56; z <= 136; z++) {
						BlockState b = s.overworld().getBlockState(new BlockPos(x, y, z));
						if (b.is(Blocks.SEAGRASS) || b.is(Blocks.TALL_SEAGRASS) || b.is(Blocks.KELP) || b.is(Blocks.KELP_PLANT)) n++;
					}
			return n;
		});
	}

	private int tidalNear(int cx, int cz) {
		return world.getServer().computeOnServer(s -> {
			int n = 0;
			for (BlockPos p : BlockPos.betweenClosed(cx - 5, 63, cz - 5, cx + 5, 64, cz + 5))
				if (s.overworld().getBlockState(p).is(TideContent.TIDAL_WATER_BLOCK)) n++;
			return n;
		});
	}

	private Double boat(BlockPos c, boolean wantX) {
		return world.getServer().computeOnServer(s -> {
			List<AbstractBoat> b = s.overworld().getEntitiesOfClass(AbstractBoat.class, new AABB(c).inflate(40));
			return b.isEmpty() ? null : (Double) (wantX ? b.get(0).getX() : b.get(0).getY());
		});
	}

	/** Nearest spot to 192,96 where a 25x11 pad is all tidal biome and touches open sea. */
	private BlockPos findPad() {
		return world.getServer().computeOnServer(s -> {
			ServerLevel l = s.overworld();
			BlockPos best = null;
			double bestScore = -1e9;
			for (int cx = 165; cx <= 219; cx += 2)
				for (int cz = 65; cz <= 127; cz += 2) {
					boolean ok = true;
					int wet = 0;
					for (int x = cx - 13; x <= cx + 13 && ok; x++)
						for (int z = cz - 6; z <= cz + 6 && ok; z++) {
							BlockPos p = new BlockPos(x, 63, z);
							Holder<Biome> b = l.getBiome(p);
							ok = b.is(BiomeTags.IS_BEACH) || b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_RIVER);
							if (l.getFluidState(p.below()).is(FluidTags.WATER)) wet++;
						}
					if (!ok || wet == 0) continue;
					double score = -Math.abs(wet - 100) - Math.hypot(cx - 192, cz - 96) * 0.5;
					if (score > bestScore) { bestScore = score; best = new BlockPos(cx, 63, cz); }
				}
			if (best == null) throw new AssertionError("no beach big enough for the test pad");
			return best;
		});
	}
}
