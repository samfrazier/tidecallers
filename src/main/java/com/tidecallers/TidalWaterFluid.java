package com.tidecallers;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.references.ItemIds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.level.material.WaterFluid;

/**
 * Water the tide places above sea level. It behaves like ordinary water in every way that
 * matters to players (it's in the {@code minecraft:water} tag, so you swim, drown, fish and
 * float boats in it, and a bucket picks up a normal water bucket) with one difference:
 * it never flows. Breaking or placing blocks next to it can't make it spill across the beach
 * or pour into caves, and the tide can always remove exactly what it put down.
 */
public class TidalWaterFluid extends WaterFluid {
	public TidalWaterFluid() {
		// Same properties as vanilla water (see Fluids.WATER).
		super(Properties.of()
			.bucketItem(ItemIds.WATER_BUCKET)
			.soundEvent(SoundEvents.BUCKET_FILL)
			.dripParticle(ParticleTypes.DRIPPING_WATER)
			.explosionResistance(100.0f)
			.drag(0.8f)
			.fogType(FogType.WATER)
			.useCameraPositionForFogDetection()
			.fallDistanceMultiplier(0.0f)
			.dripstoneTransferProbability(0.17578125)
			.pathfindable());
	}

	@Override
	public BlockState createLegacyBlock(FluidState state) {
		return TideContent.TIDAL_WATER_BLOCK.defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state));
	}

	/** Never makes new sources. */
	@Override
	protected boolean canConvertToSource(ServerLevel level) {
		return false;
	}

	/** Never spreads. Fluid ticks still get scheduled by neighbour updates; they just do nothing. */
	@Override
	public void tick(ServerLevel level, BlockPos pos, BlockState blockState, FluidState fluidState) {
	}
}
