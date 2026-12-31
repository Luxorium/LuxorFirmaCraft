/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.SurvivalWeather;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.WeatherCommand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WeatherCommand.class)
public abstract class CalendarNativeWeatherMixin
{
    @Inject(method = {"setClear", "setRain", "setThunder"}, at = @At("HEAD"), cancellable = true)
    private static void tfc$managedWeather(CommandSourceStack source, int duration, CallbackInfoReturnable<Integer> cir)
    {
        if (!SurvivalWeather.managed(source.getLevel())) return;
        source.sendFailure(Component.translatable("tfc.commands.disabled_by_tfc", "/time set clear/rain"));
        cir.setReturnValue(0);
    }
}
