/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.dries007.tfc.fabric.*;
import net.minecraft.world.level.Level;

/** Rain falls somewhere most of the time, so it does not darken the whole world for the server. */
@Mixin(targets = "net.minecraft.world.attribute.WeatherAttributes$WeatherAccess$1")
abstract class WeatherDarknessMixin
{
    @WrapOperation(method = "rainLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getRainLevel(F)F"))
    private float lfc$noGlobalRain(Level level, float partial, Operation<Float> original) { return level instanceof net.minecraft.server.level.ServerLevel server && SurvivalWeather.managed(server) ? 0 : original.call(level, partial); }
    @WrapOperation(method = "thunderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getThunderLevel(F)F"))
    private float lfc$noGlobalThunder(Level level, float partial, Operation<Float> original) { return level instanceof net.minecraft.server.level.ServerLevel server && SurvivalWeather.managed(server) ? 0 : original.call(level, partial); }
}
