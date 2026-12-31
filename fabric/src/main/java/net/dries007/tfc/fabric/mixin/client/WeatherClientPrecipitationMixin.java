/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin.client;

import net.dries007.tfc.fabric.WeatherClientClimate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
abstract class WeatherClientPrecipitationMixin
{
    @Inject(method = "getPrecipitationAt", at = @At("HEAD"), cancellable = true)
    private void tfc$localPrecipitation(BlockPos pos, CallbackInfoReturnable<Biome.Precipitation> cir)
    {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        var level = (ClientLevel) (Object) this;
        var chunk = level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
        WeatherClientClimate.precipitation(player, chunk, pos).ifPresent(cir::setReturnValue);
    }
}
