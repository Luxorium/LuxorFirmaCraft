/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.dries007.tfc.fabric.*;
import net.minecraft.world.level.Level;

@Mixin(Level.class)
abstract class WeatherRainLevelMixin
{
    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
    private void lfc$localRain(float partialTick, CallbackInfoReturnable<Float> cir)
    {
        final Level level = (Level) (Object) this;
        if (level.isClientSide() && WeatherView.managed(level)) cir.setReturnValue(WeatherView.rainLevel(partialTick));
    }
}
