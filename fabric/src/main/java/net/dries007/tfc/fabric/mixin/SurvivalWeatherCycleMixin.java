/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.SurvivalWeather;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class SurvivalWeatherCycleMixin
{
    @Inject(method = "advanceWeatherCycle", at = @At("HEAD"))
    private void tfc$prepareWeather(CallbackInfo ci)
    {
        SurvivalWeather.prepare((ServerLevel) (Object) this);
    }

    @Redirect(method = "advanceWeatherCycle", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;"))
    private Object tfc$useClimateSchedule(GameRules rules, GameRule<?> rule)
    {
        return rule == GameRules.ADVANCE_WEATHER && SurvivalWeather.managed((ServerLevel) (Object) this) ? Boolean.FALSE : rules.get(rule);
    }
}
