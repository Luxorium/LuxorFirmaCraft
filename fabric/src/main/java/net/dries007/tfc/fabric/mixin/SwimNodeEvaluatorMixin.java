/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.pathfinder.SwimNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import net.dries007.tfc.fabric.SpawnFauna;

@Mixin(SwimNodeEvaluator.class)
abstract class SwimNodeEvaluatorMixin
{
    @ModifyArg(method = "getPathTypeOfMob", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;is(Lnet/minecraft/tags/TagKey;)Z"))
    private TagKey<Fluid> tfc$swimming(TagKey<Fluid> tag)
    {
        return tag == FluidTags.WATER ? SpawnFauna.ANY_WATER : tag;
    }
}
