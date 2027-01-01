/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.client.gui.components.debug.DebugEntryPosition;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.dries007.tfc.fabric.ClimateDebug;

@Mixin(DebugEntryPosition.class)
public abstract class ClimateDebugMixin
{
    @Inject(method = "display", at = @At("TAIL"))
    private void tfc$climateDebug(DebugScreenDisplayer out, Level level, LevelChunk clientChunk, LevelChunk serverChunk, CallbackInfo ci)
    {
        ClimateDebug.display(out, clientChunk);
    }
}
