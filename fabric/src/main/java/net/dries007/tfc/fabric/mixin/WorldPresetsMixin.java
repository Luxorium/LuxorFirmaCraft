/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.dries007.tfc.fabric.Geology;

@Mixin(WorldPresets.class)
public abstract class WorldPresetsMixin
{
    @Inject(method = "createNormalWorldDimensions", at = @At("HEAD"), cancellable = true)
    private static void useTFCWorldAsDefault(HolderLookup.Provider registries, CallbackInfoReturnable<WorldDimensions> cir)
    {
        registries.lookupOrThrow(Registries.WORLD_PRESET).get(Geology.defaultPreset())
            .ifPresent(preset -> cir.setReturnValue(preset.value().createWorldDimensions()));
    }
}
