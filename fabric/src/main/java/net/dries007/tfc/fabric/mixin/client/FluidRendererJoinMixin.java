/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.dries007.tfc.fabric.WaterJoins;

/** Joins the kinds of water in the vanilla fluid renderer. */
@Mixin(FluidRenderer.class)
public abstract class FluidRendererJoinMixin
{
    @WrapOperation(method = "isNeighborSameFluid",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;is(Ljava/lang/Object;)Z"))
    private static boolean tfc$joinNeighbor(FluidState state, Object fluid, Operation<Boolean> original)
    {
        return original.call(state, fluid) || WaterJoins.joins(state, fluid);
    }

    @WrapOperation(method = "getHeight(Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/world/level/material/Fluid;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/material/FluidState;)F",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;is(Ljava/lang/Object;)Z"))
    private boolean tfc$joinHeight(FluidState state, Object fluid, Operation<Boolean> original)
    {
        return original.call(state, fluid) || WaterJoins.joins(state, fluid);
    }
}
