/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.dries007.tfc.fabric.WeatherClientClimate;

@Mixin(Biome.class)
abstract class BiomePrecipitationMixin
{
    @Inject(method = "getPrecipitationAt", at = @At("RETURN"), cancellable = true)
    private void tfc$climatePrecipitation(BlockPos pos, int seaLevel, CallbackInfoReturnable<Biome.Precipitation> cir)
    {
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread() || client.player == null || client.level == null) return;
        var chunk = client.level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
        WeatherClientClimate.precipitation(client.player, chunk, pos).ifPresent(cir::setReturnValue);
    }
}
