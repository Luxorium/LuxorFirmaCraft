/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin.shaders;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.dries007.tfc.fabric.WaterJoins;

/** Joins the kinds of water in Sodium's own fluid renderer, which only uses the type to compare neighbours. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.DefaultFluidRenderer", remap = false)
public abstract class SodiumFluidJoinMixin
{
    @ModifyExpressionValue(method = {"isFullBlockFluidSideVisible", "sampleFluidHeight", "render", "visitExposureNeighbor"},
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;getType()Lnet/minecraft/world/level/material/Fluid;"))
    private Fluid tfc$joinWater(Fluid fluid)
    {
        return WaterJoins.drawnAs(fluid);
    }

    @WrapOperation(method = "visitExposureNeighbor",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;isSourceOfType(Lnet/minecraft/world/level/material/Fluid;)Z"))
    private boolean tfc$joinWaterSource(FluidState state, Fluid fluid, Operation<Boolean> original)
    {
        return original.call(state, fluid) || state.isSource() && WaterJoins.joins(state, fluid);
    }
}
