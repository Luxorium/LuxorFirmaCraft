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
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;

@Mixin(AtmosphericFogEnvironment.class)
abstract class WeatherAirFogMixin
{
    @Inject(method = "setupFog", at = @At("TAIL"))
    private void lfc$fog(net.minecraft.client.renderer.fog.FogData data, net.minecraft.client.Camera camera, net.minecraft.client.multiplayer.ClientLevel level,
        float renderDistance, net.minecraft.client.DeltaTracker delta, CallbackInfo ci) { WeatherView.airFog(data, level, camera.blockPosition(), renderDistance); }
}
