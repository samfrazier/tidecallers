package com.tidecallers;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.Arrays;

/**
 * Moves the sea up and down in loaded coastal chunks.
 *
 * <p>How it stays cheap:
 * <ul>
 *   <li>Only chunks with ocean/beach/river biomes, or water at sea level, are tracked at all.</li>
 *   <li>Only the band of {@link TideModel#MAX_SHIFT} blocks above and below sea level is ever touched.</li>
 *   <li>A fixed budget of chunks is processed per tick, round-robin, so a tide change ripples
 *       across the coast over a few seconds instead of in one lag spike.</li>
 *   <li>Rising water is {@link TidalWaterFluid}, which never flows, and it is placed with every
 *       block side effect suppressed, so it can't spill across the beach or pour into caves.</li>
 * </ul>
 */
public final class TideManager {
	public static final TideManager INSTANCE = new TideManager();

	/** Chunks that do real work per tick. */
	private static final int CHUNKS_PER_TICK = 8;
	/** Already-settled chunks we may skip past per tick while looking for work. */
	private static final int MAX_SKIPS_PER_TICK = 512;
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS;

	private static final BlockState WATER = Blocks.WATER.defaultBlockState();
	/** What the rising tide places: looks and acts like water but never flows. */
	private static final BlockState TIDAL_WATER = TideContent.TIDAL_WATER_BLOCK.defaultBlockState();
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();

	/** Which columns have a tidal biome (256 entries, index z*16+x), for each loaded tracked chunk. */
	private final Long2ObjectOpenHashMap<boolean[]> masks = new Long2ObjectOpenHashMap<>();
	private final LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
	/** Keys currently in {@link #queue}, so a chunk that reloads isn't queued twice. */
	private final LongOpenHashSet queued = new LongOpenHashSet();

	/** Set by /tide force; null means follow the natural tide. */
	private Double forcedOffset;

	private TideManager() {}

	// ---------------------------------------------------------------- state

	public static boolean isTidal(Level level) {
		return level.dimension() == Level.OVERWORLD;
	}

	public double currentOffset(ServerLevel level) {
		return forcedOffset != null ? forcedOffset : TideModel.offset(level.getOverworldClockTime());
	}

	public int currentFill(ServerLevel level) {
		return TideModel.fillHeight(level.getSeaLevel(), currentOffset(level));
	}

	public Double forcedOffset() {
		return forcedOffset;
	}

	public void setForcedOffset(Double offset) {
		this.forcedOffset = offset;
	}

	/** Loaded coastal chunks the current tide hasn't finished with yet. */
	public int unsettledChunks(ServerLevel level) {
		int fill = currentFill(level);
		int count = 0;
		for (long key : masks.keySet()) {
			LevelChunk chunk = level.getChunkSource().getChunkNow(keyX(key), keyZ(key));
			if (chunk == null) continue;
			TideChunkData d = chunk.getAttached(Tidecallers.TIDE_DATA);
			if (d == null || !d.settled || d.applied != fill) count++;
		}
		return count;
	}

	// ---------------------------------------------------------------- events

	public void onChunkLoad(ServerLevel level, LevelChunk chunk) {
		if (!isTidal(level)) return;
		TideChunkData d = chunk.getAttached(Tidecallers.TIDE_DATA);
		boolean[] mask = computeMask(chunk, level.getSeaLevel());
		// Dry inland chunks are only tracked if the tide has washed into them (see wake).
		if (mask == null && d != null && !(d.added.isEmpty() && d.drained.isEmpty())) mask = new boolean[256];
		if (mask == null) return;
		track(chunk, mask);
		if (d != null) d.settled = false;
		// Neighbours may have been waiting for this chunk to tell whether their water is open sea.
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				if (dx != 0 || dz != 0) wake(level, chunk.getPos().x() + dx, chunk.getPos().z() + dz, false);
			}
		}
	}

	private void track(LevelChunk chunk, boolean[] mask) {
		long key = key(chunk.getPos().x(), chunk.getPos().z());
		masks.put(key, mask);
		if (queued.add(key)) queue.enqueue(key);
	}

	public void onChunkUnload(ServerLevel level, LevelChunk chunk) {
		if (!isTidal(level)) return;
		// The queue entry is dropped lazily the next time it comes round.
		masks.remove(key(chunk.getPos().x(), chunk.getPos().z()));
	}

	public void onServerStopped() {
		masks.clear();
		queue.clear();
		queued.clear();
		forcedOffset = null;
	}

	public void tick(ServerLevel level) {
		if (!isTidal(level) || queue.isEmpty()) return;
		int fill = currentFill(level);

		int processed = 0;
		int skipped = 0;
		int remaining = queue.size();
		while (remaining-- > 0 && processed < CHUNKS_PER_TICK && skipped < MAX_SKIPS_PER_TICK) {
			long key = queue.dequeueLong();
			boolean[] mask = masks.get(key);
			LevelChunk chunk = mask == null ? null : level.getChunkSource().getChunkNow(keyX(key), keyZ(key));
			if (chunk == null) { // unloaded: drop from the queue
				masks.remove(key);
				queued.remove(key);
				continue;
			}
			queue.enqueue(key);

			TideChunkData d = chunk.getAttachedOrCreate(Tidecallers.TIDE_DATA);
			if (d.settled && d.applied == fill) {
				skipped++;
				continue;
			}
			step(level, chunk, mask, d, fill);
			processed++;
		}
	}

	// ---------------------------------------------------------------- the actual tide

	/**
	 * Brings one chunk one step closer to the target fill height. Falling tides and the low-tide
	 * drain finish in one pass; rising water creeps one block outward per pass so you can watch
	 * it come in across the beach.
	 */
	private void step(ServerLevel level, LevelChunk chunk, boolean[] mask, TideChunkData d, int fill) {
		int sea = level.getSeaLevel();
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		boolean changed = false;
		// Only needed when moving away from the resting level; undoing our own work uses the saved cells.
		SeaFinder finder = new SeaFinder(level);
		boolean[] seaColumns = fill == sea ? null : finder.seaColumns(chunk);
		boolean[] nearSea = fill > sea ? finder.nearSea(chunk) : null;

		// 1. Tide going out above sea level: remove water we placed that is now too high.
		for (IntIterator it = d.added.iterator(); it.hasNext(); ) {
			int c = it.nextInt();
			if (TideChunkData.y(c) < fill) continue;
			p.set(minX + TideChunkData.x(c), TideChunkData.y(c), minZ + TideChunkData.z(c));
			BlockState current = chunk.getBlockState(p);
			// Plain water is accepted too, for chunks saved before tidal water existed.
			if (current == TIDAL_WATER || current == WATER) level.setBlock(p, AIR, FLAGS);
			it.remove();
			changed = true;
		}

		// 2. Tide coming back in below sea level: refill the ocean water we drained.
		//    Bottom layer first, so plants find the rest of themselves below. The height is the top bits
		//    of a packed cell, so sorting the cells sorts them by height.
		int[] drained = d.drained.toIntArray();
		Arrays.sort(drained);
		for (int c : drained) {
			if (TideChunkData.y(c) >= fill) break;
			p.set(minX + TideChunkData.x(c), TideChunkData.y(c), minZ + TideChunkData.z(c));
			BlockState plant = d.plants.remove(c);
			if (chunk.getBlockState(p).isAir()) {
				level.setBlock(p, WATER, FLAGS);
				if (plant != null) regrow(level, p, plant);
			}
			d.drained.remove(c);
			changed = true;
		}

		// 3. Low tide: drain the ocean surface down to the fill height, top layer first.
		for (int y = sea - 1; y >= fill; y--) {
			for (int i = 0; i < 256; i++) {
				if (!seaColumns[i]) continue;
				int lx = i & 15, lz = i >> 4;
				p.set(minX + lx, y, minZ + lz);
				BlockState current = chunk.getBlockState(p);
				boolean plant = growsInSea(current);
				if (current != WATER && !plant) continue;
				// Only drain a surface: skip water with more water (or a waterlogged block) above it.
				p.setY(y + 1);
				boolean coveredByWater = chunk.getBlockState(p).getFluidState().is(FluidTags.WATER);
				p.setY(y);
				if (coveredByWater) continue;
				level.setBlock(p, AIR, FLAGS);
				int c = TideChunkData.pack(lx, y, lz);
				d.drained.add(c);
				if (plant) {
					d.plants.put(c, current);
					trimBelow(level, p, current);
				}
				changed = true;
			}
		}

		// 4. High tide: water creeps one block into air that touches existing water.
		//    Candidates are gathered before placing anything so the spread advances one block per pass.
		if (fill > sea) {
			IntArrayList toFill = new IntArrayList();
			for (int y = sea; y < fill; y++) {
				for (int i = 0; i < 256; i++) {
					if (!mask[i] && !nearSea[i]) continue;
					int lx = i & 15, lz = i >> 4;
					int x = minX + lx, z = minZ + lz;
					p.set(x, y, z);
					if (!chunk.getBlockState(p).isAir()) continue;

					BlockState below = blockAt(level, chunk, p.set(x, y - 1, z));
					// The sea lifts straight up; a pool or moat doesn't, though the tide can wash over it.
					boolean fed = y == sea ? seaColumns[i] : below == TIDAL_WATER;
					// Water may also arrive sideways, but only onto something it can rest on.
					if (!fed && !below.isAir()) {
						fed = blockAt(level, chunk, p.set(x + 1, y, z)) == TIDAL_WATER
							|| blockAt(level, chunk, p.set(x - 1, y, z)) == TIDAL_WATER
							|| blockAt(level, chunk, p.set(x, y, z + 1)) == TIDAL_WATER
							|| blockAt(level, chunk, p.set(x, y, z - 1)) == TIDAL_WATER;
					}
					if (fed) toFill.add(TideChunkData.pack(lx, y, lz));
				}
			}

			boolean touchedEdge = false;
			for (int k = 0; k < toFill.size(); k++) {
				int c = toFill.getInt(k);
				int lx = TideChunkData.x(c), lz = TideChunkData.z(c);
				p.set(minX + lx, TideChunkData.y(c), minZ + lz);
				level.setBlock(p, TIDAL_WATER, FLAGS);
				d.added.add(c);
				if (lx == 0 || lx == 15 || lz == 0 || lz == 15) touchedEdge = true;
			}
			if (!toFill.isEmpty()) changed = true;
			// Water reaching the chunk border lets neighbouring chunks keep the spread going.
			if (touchedEdge) wakeNeighbours(level, chunk.getPos().x(), chunk.getPos().z());
		}

		d.applied = fill;
		d.settled = !changed;
		if (changed) chunk.markUnsaved();
	}

	/** Blocks that fill their cell with water and only live in it, so they come and go with the sea. */
	private static boolean growsInSea(BlockState state) {
		return state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS)
			|| state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT) || state.is(Blocks.BUBBLE_COLUMN);
	}

	/** The top of a plant just went with the tide: makes the part still under water a whole, shorter plant. */
	private static void trimBelow(ServerLevel level, BlockPos top, BlockState removed) {
		BlockPos pos = top.below();
		BlockState below = level.getBlockState(pos);
		if (removed.is(Blocks.TALL_SEAGRASS) && below.is(Blocks.TALL_SEAGRASS)) {
			level.setBlock(pos, Blocks.SEAGRASS.defaultBlockState(), FLAGS);
		} else if (removed.is(Blocks.KELP) && below.is(Blocks.KELP_PLANT)) {
			// Keeps the age, which decides how much taller the kelp may still grow.
			level.setBlock(pos, removed, FLAGS);
		}
	}

	/** Puts a plant back into its refilled cell, unless what it grew on is gone (say, a player cut it). */
	private static void regrow(ServerLevel level, BlockPos pos, BlockState plant) {
		BlockPos below = pos.below();
		BlockState root = level.getBlockState(below);
		if (plant.is(Blocks.TALL_SEAGRASS) && plant.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER) {
			if (!root.is(Blocks.SEAGRASS)) return;
			level.setBlock(below, plant.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), FLAGS);
		} else if (plant.is(Blocks.KELP) && root.is(Blocks.KELP)) {
			level.setBlock(below, Blocks.KELP_PLANT.defaultBlockState(), FLAGS);
		} else if (!plant.canSurvive(level, pos)) {
			return;
		}
		level.setBlock(pos, plant, FLAGS);
	}

	private void wakeNeighbours(ServerLevel level, int cx, int cz) {
		wake(level, cx + 1, cz, true);
		wake(level, cx - 1, cz, true);
		wake(level, cx, cz + 1, true);
		wake(level, cx, cz - 1, true);
	}

	/** Makes a chunk look at its water again. With {@code reach}, starts tracking it if the tide just arrived there. */
	private void wake(ServerLevel level, int cx, int cz, boolean reach) {
		boolean tracked = masks.containsKey(key(cx, cz));
		if (!tracked && !reach) return;
		LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
		if (chunk == null) return;
		if (!tracked) track(chunk, new boolean[256]);
		TideChunkData d = chunk.getAttached(Tidecallers.TIDE_DATA);
		if (d != null) d.settled = false;
	}

	// ---------------------------------------------------------------- helpers

	/** Reads a block, staying inside this chunk when possible and never loading a new chunk. */
	private static BlockState blockAt(ServerLevel level, LevelChunk chunk, BlockPos pos) {
		if ((pos.getX() >> 4) == chunk.getPos().x() && (pos.getZ() >> 4) == chunk.getPos().z()) {
			return chunk.getBlockState(pos);
		}
		LevelChunk other = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		return other == null ? AIR : other.getBlockState(pos);
	}

	/**
	 * Which columns of this chunk have a tidal biome, or null if the chunk needs no tracking. A chunk
	 * with water but no tidal biome is tracked with an empty mask, as the sea may reach into it.
	 */
	private static boolean[] computeMask(LevelChunk chunk, int seaLevel) {
		boolean[] mask = new boolean[256];
		boolean any = false;
		int minX = chunk.getPos().getMinBlockX();
		int minZ = chunk.getPos().getMinBlockZ();
		// Biomes are stored at 4x4x4 resolution, so sample once per 4x4 group of columns.
		for (int qx = 0; qx < 4; qx++) {
			for (int qz = 0; qz < 4; qz++) {
				Holder<Biome> biome = chunk.getBiome(minX + qx * 4, seaLevel, minZ + qz * 4);
				if (!(biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH) || biome.is(BiomeTags.IS_RIVER))) continue;
				any = true;
				for (int dx = 0; dx < 4; dx++) {
					for (int dz = 0; dz < 4; dz++) {
						mask[(qz * 4 + dz) * 16 + (qx * 4 + dx)] = true;
					}
				}
			}
		}
		if (!any) {
			BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
			for (int i = 0; i < 256 && !any; i++) {
				any = chunk.getBlockState(p.set(minX + (i & 15), seaLevel - 1, minZ + (i >> 4))).getFluidState().is(FluidTags.WATER);
			}
		}
		return any ? mask : null;
	}

	static long key(int cx, int cz) {
		return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
	}

	static int keyX(long key) {
		return (int) (key >> 32);
	}

	static int keyZ(long key) {
		return (int) key;
	}
}
