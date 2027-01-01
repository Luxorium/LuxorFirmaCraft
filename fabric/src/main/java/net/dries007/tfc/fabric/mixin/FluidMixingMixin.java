/* Adapted from TFC's FlowingFluidMixin and WaterMixin, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.dries007.tfc.fabric.FluidMixing;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.WaterFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every thin liquid of TFC is a kind of water here, so this leaves lava and molten metals alone. */
@Mixin(FlowingFluid.class)
public abstract class FluidMixingMixin
{
    @Inject(method = "getNewLiquid", at = @At("HEAD"), cancellable = true)
    private void tfc$mix(ServerLevel level, BlockPos pos, BlockState state, CallbackInfoReturnable<FluidState> cir)
    {
        if ((Object) this instanceof WaterFluid water) cir.setReturnValue(FluidMixing.flowInto(water, level, pos, state, water.getDropOff(level)));
    }

    @ModifyReturnValue(method = "isSourceBlockOfThisType", at = @At("RETURN"))
    private boolean tfc$anyWater(boolean original, FluidState state)
    {
        return original || state.isSource() && (Object) this instanceof WaterFluid water && FluidMixing.same(water, state.getType());
    }
}
