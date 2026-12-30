package com.tidecallers.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tidecallers.TideContent;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Shows the splash trail of an approaching fish in tidal water too; vanilla checks for exact water. */
@Mixin(FishingHook.class)
abstract class FishingHookMixin {
	@WrapOperation(method = "catchingFish", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/material/FluidState;is(Ljava/lang/Object;)Z"))
	private boolean tidecallers$splashInTidalWater(FluidState state, Object fluid, Operation<Boolean> original) {
		return original.call(state, fluid) || state.getType() == TideContent.TIDAL_WATER;
	}
}
