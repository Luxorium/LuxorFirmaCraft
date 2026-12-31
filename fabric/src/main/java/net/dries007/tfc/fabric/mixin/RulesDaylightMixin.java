/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

@Mixin(DaylightDetectorBlock.class)
abstract class RulesDaylightMixin
{
    @WrapOperation(method = "updateSignalStrength", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEffectiveSkyBrightness(Lnet/minecraft/core/BlockPos;)I"))
    private static int lfc$localBrightness(Level level, BlockPos pos, Operation<Integer> original)
    { return Solar.managed(level) ? level.getBrightness(LightLayer.SKY, pos) - Solar.skyDarken((ServerLevel) level, pos) : original.call(level, pos); }

    @WrapOperation(method = "updateSignalStrength", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;getValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/core/BlockPos;)Ljava/lang/Object;"))
    private static Object lfc$localSun(net.minecraft.world.attribute.EnvironmentAttributeSystem system, net.minecraft.world.attribute.EnvironmentAttribute<?> attribute,
        BlockPos pos, Operation<Object> original, @Local(argsOnly = true) Level level)
    { return Solar.managed(level) ? (Object) Solar.sunAngle((ServerLevel) level, pos) : original.call(system, attribute, pos); }
}
