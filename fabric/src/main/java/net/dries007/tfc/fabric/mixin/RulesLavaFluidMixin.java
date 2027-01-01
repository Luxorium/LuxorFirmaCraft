/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.dries007.tfc.fabric.SpawnFauna;
import net.dries007.tfc.fabric.WorldRules;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(LavaFluid.class)
abstract class RulesLavaFluidMixin
{
    @WrapOperation(method = "spreadTo", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;is(Lnet/minecraft/tags/TagKey;)Z"))
    private boolean tfc$water(FluidState fluid, TagKey<Fluid> tag, Operation<Boolean> original)
    {
        return original.call(fluid, tag) || tag == FluidTags.WATER && fluid.is(SpawnFauna.ANY_WATER);
    }

    @ModifyArg(method = "spreadTo", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelAccessor;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"), index = 1)
    private BlockState lfc$cooled(BlockState state) { return WorldRules.cooledLava(state); }
}
