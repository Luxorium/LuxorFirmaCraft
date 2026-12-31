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
import net.minecraft.world.attribute.EnvironmentAttribute;

@Mixin(targets = "net.minecraft.world.attribute.EnvironmentAttributeSystem$BiomeLayer")
abstract class WeatherColorMixin
{
    @Shadow @Final private EnvironmentAttribute<?> attribute;

    @ModifyReturnValue(method = "applyPositional", at = @At("RETURN"))
    private Object lfc$climateColor(Object original, @Local(argsOnly = true) net.minecraft.world.phys.Vec3 pos) { return WeatherView.color(attribute, pos, original); }
}
