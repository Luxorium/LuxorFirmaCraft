/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.SurvivalWeather;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
abstract class SurvivalPrecipitationMixin
{
    @Inject(method = "precipitationAt", at = @At("HEAD"), cancellable = true)
    private void tfc$precipitation(BlockPos pos, CallbackInfoReturnable<Biome.Precipitation> cir)
    {
        if ((Object) this instanceof ServerLevel level && SurvivalWeather.managed(level))
            cir.setReturnValue(SurvivalWeather.precipitation(level, pos));
    }
}
