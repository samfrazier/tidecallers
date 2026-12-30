package com.tidecallers;

import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Works out which water is part of the sea, so the tide moves that and leaves enclosed water
 * (pools, moats, farms, rock pools) alone.
 *
 * <p>Water counts as sea when, at normal sea level, it is connected to at least {@link #SEA_SIZE}
 * columns of water. Biomes aren't considered, because their borders cut straight across open water
 * and would leave ledges in it. The one exception is swamps, which stay still: their lily pads would
 * leave holes in a rising tide.
 *
 * <p>"At normal sea level" includes water the tide has currently drained, so the answer doesn't
 * change as the tide goes in and out. One instance is used for one chunk pass and then discarded.
 */
final class SeaFinder {
	/** Connected water columns needed to count as sea. A one-block moat around a 100x100 castle is 404. */
	static final int SEA_SIZE = 512;
	/** How far high tide may wash onto low land outside beach, ocean and river biomes. */
	static final int BANK_REACH = 8;

	private static final int[] DX = {1, -1, 0, 0};
	private static final int[] DZ = {0, 0, 1, -1};

	private final ServerLevel level;
	private final int surfaceY;
	/** Water at rest per chunk; a null value means the chunk isn't loaded. */
	private final Long2ObjectOpenHashMap<boolean[]> water = new Long2ObjectOpenHashMap<>();
	/** Water columns already judged: true if they belong to a big enough body of water. */
	private final Long2BooleanOpenHashMap big = new Long2BooleanOpenHashMap();

	SeaFinder(ServerLevel level) {
		this.level = level;
		this.surfaceY = level.getSeaLevel() - 1;
	}

	/** Sea columns of this chunk, index z*16+x. */
	boolean[] seaColumns(LevelChunk chunk) {
		boolean[] sea = new boolean[256];
		int minX = chunk.getPos().getMinBlockX(), minZ = chunk.getPos().getMinBlockZ();
		for (int i = 0; i < 256; i++) sea[i] = isSea(minX + (i & 15), minZ + (i >> 4));
		return sea;
	}

	/** Columns of this chunk within {@link #BANK_REACH} steps of the sea. */
	boolean[] nearSea(LevelChunk chunk) {
		int minX = chunk.getPos().getMinBlockX(), minZ = chunk.getPos().getMinBlockZ();
		boolean[] near = new boolean[256];
		LongOpenHashSet seen = new LongOpenHashSet();
		LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
		for (int x = minX - BANK_REACH; x < minX + 16 + BANK_REACH; x++) {
			for (int z = minZ - BANK_REACH; z < minZ + 16 + BANK_REACH; z++) {
				if (!isSea(x, z)) continue;
				seen.add(TideManager.key(x, z));
				queue.enqueue(TideManager.key(x, z));
			}
		}
		for (int step = 0; !queue.isEmpty(); step++) {
			for (int n = queue.size(); n > 0; n--) {
				long p = queue.dequeueLong();
				int x = TideManager.keyX(p), z = TideManager.keyZ(p);
				if ((x >> 4) == (minX >> 4) && (z >> 4) == (minZ >> 4)) near[(z & 15) * 16 + (x & 15)] = !isSwamp(x, z);
				if (step == BANK_REACH) continue;
				for (int d = 0; d < 4; d++) {
					long next = TideManager.key(x + DX[d], z + DZ[d]);
					if (seen.add(next)) queue.enqueue(next);
				}
			}
		}
		return near;
	}

	private boolean isSea(int x, int z) {
		if (!isWater(x, z)) return false;
		long key = TideManager.key(x, z);
		if (!big.containsKey(key)) explore(key);
		return big.get(key) && !isSwamp(x, z);
	}

	/**
	 * Follows connected water, stopping once it is big enough to be sea or meets water that is. A body
	 * that runs into an unloaded chunk first is treated as not sea for now; the tide looks again when
	 * that chunk loads.
	 */
	private void explore(long start) {
		LongOpenHashSet seen = new LongOpenHashSet();
		LongArrayList body = new LongArrayList();
		seen.add(start);
		body.add(start);
		boolean isBig = false;
		for (int k = 0; k < body.size() && !isBig; k++) {
			int x = TideManager.keyX(body.getLong(k)), z = TideManager.keyZ(body.getLong(k));
			for (int d = 0; d < 4 && !isBig; d++) {
				int nx = x + DX[d], nz = z + DZ[d];
				long next = TideManager.key(nx, nz);
				if (!isWater(nx, nz) || !seen.add(next)) continue;
				body.add(next);
				isBig = body.size() >= SEA_SIZE || big.get(next);
			}
		}
		for (int k = 0; k < body.size(); k++) big.put(body.getLong(k), isBig);
	}

	private boolean isSwamp(int x, int z) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		return chunk != null && chunk.getBiome(x, surfaceY, z).is(Biomes.SWAMP);
	}

	private boolean isWater(int x, int z) {
		boolean[] w = waterOf(x >> 4, z >> 4);
		return w != null && w[(z & 15) * 16 + (x & 15)];
	}

	/** Water at the normal surface height, counting columns the tide has drained; null if not loaded. */
	private boolean[] waterOf(int cx, int cz) {
		long key = TideManager.key(cx, cz);
		if (water.containsKey(key)) return water.get(key);
		LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
		boolean[] w = null;
		if (chunk != null) {
			w = new boolean[256];
			TideChunkData d = chunk.getAttached(Tidecallers.TIDE_DATA);
			BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
			for (int i = 0; i < 256; i++) {
				int lx = i & 15, lz = i >> 4;
				w[i] = chunk.getBlockState(p.set((cx << 4) + lx, surfaceY, (cz << 4) + lz)).getFluidState().is(FluidTags.WATER)
					|| d != null && d.drained.contains(TideChunkData.pack(lx, surfaceY, lz));
			}
		}
		water.put(key, w);
		return w;
	}
}
