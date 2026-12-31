package com.tidecallers;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Per-chunk tide bookkeeping, saved with the chunk.
 *
 * <p>We record exactly which cells the tide changed so that we only ever undo our own work:
 * {@code added} holds water we placed above sea level, {@code drained} holds natural ocean water
 * we removed below sea level, with {@code plants} remembering what grew in those cells. Builds are never touched, nor is water that isn't part of the sea
 * (see {@link SeaFinder}).
 *
 * <p>Cells are packed as {@code (y << 8) | (localZ << 4) | localX}.
 */
public final class TideChunkData {
	public static final int UNSET = Integer.MIN_VALUE;

	public static final Codec<TideChunkData> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.INT.fieldOf("applied").forGetter(d -> d.applied),
		Codec.INT.listOf().fieldOf("added").forGetter(d -> new IntArrayList(d.added)),
		Codec.INT.listOf().fieldOf("drained").forGetter(d -> new IntArrayList(d.drained)),
		Plant.CODEC.listOf().optionalFieldOf("plants", List.of()).forGetter(d -> d.plants.int2ObjectEntrySet().stream()
			.map(e -> new Plant(e.getIntKey(), e.getValue())).toList())
	).apply(i, TideChunkData::new));

	/** Fill height this chunk was last brought to, or {@link #UNSET} if the tide has never touched it. */
	public int applied;
	public final IntOpenHashSet added;
	public final IntOpenHashSet drained;
	/** The sea plant or bubble column that stood in a drained cell; plain water has no entry. */
	public final Int2ObjectOpenHashMap<BlockState> plants = new Int2ObjectOpenHashMap<>();
	/** Not saved: true once a pass at the current fill height changed nothing. */
	public transient boolean settled;

	public TideChunkData() {
		this(UNSET, List.of(), List.of(), List.of());
	}

	private TideChunkData(int applied, List<Integer> added, List<Integer> drained, List<Plant> plants) {
		this.applied = applied;
		this.added = new IntOpenHashSet(added);
		this.drained = new IntOpenHashSet(drained);
		for (Plant plant : plants) this.plants.put(plant.cell, plant.state);
	}

	private record Plant(int cell, BlockState state) {
		static final Codec<Plant> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("cell").forGetter(Plant::cell),
			BlockState.CODEC.fieldOf("state").forGetter(Plant::state)
		).apply(i, Plant::new));
	}

	public static int pack(int localX, int y, int localZ) {
		return (y << 8) | (localZ << 4) | localX;
	}

	public static int x(int packed) {
		return packed & 15;
	}

	public static int z(int packed) {
		return (packed >> 4) & 15;
	}

	public static int y(int packed) {
		return packed >> 8;
	}
}
