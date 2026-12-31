/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;
import net.dries007.tfc.fabric.WeatherSnow;
import net.dries007.tfc.fabric.SurvivalWeather;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ServerLevel.class)
abstract class WeatherChunkMixin
{
    @Inject(method="tickChunk", at=@At("TAIL"))
    private void tfc$climateChunk(LevelChunk chunk, int randomTicks, CallbackInfo ci)
    { WeatherSnow.tickChunk((ServerLevel) (Object) this, chunk); }
    @Inject(method="tickPrecipitation", at=@At("HEAD"), cancellable=true)
    private void tfc$disableVanillaSnow(BlockPos pos, CallbackInfo ci)
    { if (SurvivalWeather.managed((ServerLevel) (Object) this)) ci.cancel(); }
}
