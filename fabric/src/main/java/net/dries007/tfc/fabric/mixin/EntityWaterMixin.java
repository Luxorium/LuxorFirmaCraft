/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidIds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Entities only treat {@code minecraft:water} itself as water, so fish drown in rivers and the sea. Every fluid with the water tag
 * counts, as it did in the versions which TFC is made for.
 */
@Mixin(Entity.class)
abstract class EntityWaterMixin
{
    @WrapOperation(method = "isInWater", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/EntityFluidInteraction;isInFluid(Lnet/minecraft/resources/ResourceKey;)Z"))
    private boolean lfc$inWater(EntityFluidInteraction fluids, ResourceKey<Fluid> key, Operation<Boolean> original)
    {
        return original.call(fluids, key) || fluids.isInFluid(FluidTags.WATER);
    }

    @WrapOperation(method = "isUnderWater", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/EntityFluidInteraction;isEyeInFluid(Lnet/minecraft/resources/ResourceKey;)Z"))
    private boolean lfc$underWater(EntityFluidInteraction fluids, ResourceKey<Fluid> key, Operation<Boolean> original)
    {
        return original.call(fluids, key) || fluids.isEyeInFluid(FluidTags.WATER);
    }

    @WrapOperation(method = "onEnterFluid", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Holder;is(Lnet/minecraft/resources/ResourceKey;)Z"))
    private boolean lfc$enterWater(Holder<Fluid> fluid, ResourceKey<Fluid> key, Operation<Boolean> original)
    {
        return original.call(fluid, key) || key == FluidIds.WATER && fluid.is(FluidTags.WATER);
    }
}
