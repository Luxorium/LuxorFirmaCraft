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

@Mixin(net.minecraft.world.entity.monster.Monster.class)
abstract class RulesMonsterMixin
{
    @WrapOperation(method = "isDarkEnoughToSpawn", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/ServerLevelAccessor;getMaxLocalRawBrightness(Lnet/minecraft/core/BlockPos;)I"))
    private static int lfc$localDarkness(ServerLevelAccessor level, BlockPos pos, Operation<Integer> original)
    { return Solar.managed(level.getLevel()) ? level.getMaxLocalRawBrightness(pos, Solar.skyDarken(level.getLevel(), pos)) : original.call(level, pos); }

    @WrapOperation(method = "isDarkEnoughToSpawn", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isThundering()Z"))
    private static boolean lfc$localThunder(ServerLevel level, Operation<Boolean> original, @Local(argsOnly = true) BlockPos pos)
    { return original.call(level) && (!Solar.managed(level) || SurvivalWeather.precipitation(level, pos) != net.minecraft.world.level.biome.Biome.Precipitation.NONE); }
}
