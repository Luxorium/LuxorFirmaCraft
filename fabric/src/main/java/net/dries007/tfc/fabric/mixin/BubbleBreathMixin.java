/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import net.dries007.tfc.fabric.Hydrothermal;
import net.dries007.tfc.fabric.config.TFCConfig;

@Mixin(LivingEntity.class)
abstract class BubbleBreathMixin
{
    // The server checks the eye block against the vanilla column before charging air.
    @WrapOperation(method = "baseTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;is(Ljava/lang/Object;)Z"))
    private boolean tfc$breatheInColumns(BlockState state, Object block, Operation<Boolean> original)
    {
        return original.call(state, block)
            || block == Blocks.BUBBLE_COLUMN && TFCConfig.SERVER.bubbleColumnProvidesAir.get() && Hydrothermal.isColumn(state);
    }
}
