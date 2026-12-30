package com.tidecallers.mixin;

import com.tidecallers.TideContent;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Since 26.4 the game asks "is this entity in {@code minecraft:water}?" by exact fluid, not by the
 * water tag. Counting tidal water as water here makes {@code isInWater()} true in it, which
 * swimming, fish, turtles, drowned, tridents, floating items and much more depend on.
 */
@Mixin(EntityFluidInteraction.class)
abstract class EntityFluidInteractionMixin {
	@ModifyVariable(method = "getOrCreateTrackerFor", at = @At("HEAD"), argsOnly = true)
	private Holder<Fluid> tidecallers$tidalWaterIsWater(Holder<Fluid> fluid) {
		return fluid.value() == TideContent.TIDAL_WATER ? Fluids.WATER.builtInRegistryHolder() : fluid;
	}
}
