/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.client.gui.screens.worldselection.PresetEditor;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.dries007.tfc.fabric.CreateTFCWorldScreen;
import net.dries007.tfc.fabric.Geology;
import net.dries007.tfc.fabric.TFCChunkGenerator;

@Mixin(WorldCreationUiState.class)
public abstract class WorldCreationUiStateMixin
{
    @Shadow public abstract WorldCreationUiState.WorldTypeEntry getWorldType();
    @Shadow public abstract net.minecraft.client.gui.screens.worldselection.WorldCreationContext getSettings();

    @Inject(method = "getPresetEditor", at = @At("HEAD"), cancellable = true)
    private void tfc$presetEditor(CallbackInfoReturnable<PresetEditor> callback)
    {
        final var preset = getWorldType().preset();
        if (preset != null && preset.is(Geology.PRESET) && getSettings().selectedDimensions().overworld() instanceof TFCChunkGenerator)
            callback.setReturnValue(CreateTFCWorldScreen::new);
    }
}
