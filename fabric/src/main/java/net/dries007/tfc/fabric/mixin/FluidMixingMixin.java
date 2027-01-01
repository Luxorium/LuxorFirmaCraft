/* Adapted from TFC's FlowingFluidMixin and WaterMixin, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.dries007.tfc.fabric.FluidMixing;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every thin liquid of TFC is a kind of water here, so this leaves lava and molten metals alone. */
// Lithium also implements isWaterHole. Wrap the shared FluidState test in either implementation.
@Mixin(value = FlowingFluid.class, priority = 1100)
public abstract class FluidMixingMixin
{
    @Inject(method = "getNewLiquid", at = @At("HEAD"), cancellable = true)
    private void tfc$mix(ServerLevel level, BlockPos pos, BlockState state, CallbackInfoReturnable<FluidState> cir)
    {
        final FlowingFluid fluid = (FlowingFluid) (Object) this;
        if (FluidMixing.handles(fluid)) cir.setReturnValue(FluidMixing.flowInto(fluid, level, pos, state, ((FlowingFluidAccess) fluid).tfc$getDropOff(level)));
    }

    // 26.4 inlined Fluid.isSame at these simulation sites. Leave registry and recipe equality exact.
    @WrapOperation(method = {"affectsFlow", "isSolidFace", "isWaterHole", "isSourceBlockOfThisType"},
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;is(Ljava/lang/Object;)Z"), require = 4)
    private boolean tfc$neighbor(FluidState state, Object fluid, Operation<Boolean> original)
    {
        return original.call(state, fluid) || fluid instanceof Fluid other && FluidMixing.same(state.getType(), other);
    }

    @WrapOperation(method = "hasSameAbove",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;is(Ljava/lang/Object;)Z"))
    private static boolean tfc$surface(FluidState state, Object above, Operation<Boolean> original)
    {
        return original.call(state, above) || above instanceof Fluid other && FluidMixing.same(state.getType(), other);
    }
}
