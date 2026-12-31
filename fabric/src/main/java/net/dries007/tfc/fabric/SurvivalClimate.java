/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.dries007.tfc.fabric.mixin.SurvivalBiomeAccessor;
import net.minecraft.server.level.ServerLevel;

/** The temperature portion of OverworldClimateModel, in degrees Celsius. */
public final class SurvivalClimate
{
    private static final float SEA_LEVEL = 63f;
    private static final AttachmentType<Snapshot> DISPLAY = AttachmentRegistry.create(LFC.id("climate_display"),
        builder -> builder.syncWith(Snapshot.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

    static void register() {}

    public record Snapshot(float averageTemperature, float temperature, float averageRainfall, float rainfall,
                           float rainfallVariance, float hemisphereScale)
    {
        private static final StreamCodec<io.netty.buffer.ByteBuf, Snapshot> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, Snapshot::averageTemperature, ByteBufCodecs.FLOAT, Snapshot::temperature,
            ByteBufCodecs.FLOAT, Snapshot::averageRainfall, ByteBufCodecs.FLOAT, Snapshot::rainfall,
            ByteBufCodecs.FLOAT, Snapshot::rainfallVariance, ByteBufCodecs.FLOAT, Snapshot::hemisphereScale, Snapshot::new);
    }

    /** Server-sampled local climate; no world seed is sent to the client. */
    public static Optional<Snapshot> snapshot(Player player)
    {
        return Optional.ofNullable(((AttachmentTarget) player).getAttached(DISPLAY));
    }

    static void sync(ServerPlayer player)
    {
        WeatherClientClimate.syncPlayer(player);
        final ServerLevel level = player.level();
        final BlockPos pos = player.blockPosition();
        final Snapshot next;
        if (level.dimension() == Level.OVERWORLD && level.getChunkSource().getGenerator() instanceof TFCChunkGenerator)
        {
            final Geology.Climate climate = Geology.climateAt(level, pos.getX(), pos.getZ());
            final float meanTemperature = averageTemperature(pos.getY(), climate.temperature());
            final float rain = seasonalRainfall(climate.rainfall(), climate.rainfallVariance(), CalendarSystem.now(level).fractionOfYear());
            final GeologyRegion region = Geology.region(level);
            final float scale = region.settings == null ? CalendarDate.TEMPERATURE_SCALE : region.settings.temperatureScale();
            next = new Snapshot(meanTemperature, temperature(level, pos), climate.rainfall(), rain, climate.rainfallVariance(), scale);
        }
        else
        {
            final Biome biome = level.getBiome(pos).value();
            final float temperature = biomeTemperature(level, pos);
            final float rain = biome.getPrecipitationAt(pos, level.getSeaLevel()) == Biome.Precipitation.NONE ? 0f : 300f;
            next = new Snapshot(temperature, temperature, rain, rain, Float.NaN, Float.NaN);
        }
        final AttachmentTarget target = (AttachmentTarget) player;
        if (!next.equals(target.getAttached(DISPLAY))) target.setAttached(DISPLAY, next);
    }

    static float averageTemperature(int y, float annualMean)
    {
        return y <= 0 ? 15f + (annualMean - 15f) * ((y + 64) / 64f)
            : annualMean - Math.clamp((y - SEA_LEVEL) * 0.16225f, 0f, 17.822f);
    }

    static float seasonalRainfall(float average, float variance, float fractionOfYear)
    {
        if (variance == 0) return average;
        final float x = fractionOfYear + 0.75f;
        return average + variance * average * (Math.abs(4f * x + 1f - 4f * (float) Math.floor(x + 0.75f)) - 1f);
    }

    /** Base river/lake contribution before seasonal rainfall, in mm/year. */
    public static float baseGroundwater(ServerLevel level, BlockPos pos)
    {
        if (!SurvivalWeather.managed(level)) return 0f;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        var saved = chunk == null ? Optional.<GeneratedChunkData.ClimateData>empty() : GeneratedChunkData.climate(chunk);
        float u = (pos.getX() & 15) / 16f, v = (pos.getZ() & 15) / 16f;
        if (saved.isPresent()) return saved.get().baseGroundwater().getValue(u, v);
        // Match generation's pre-carving elevation adjustment when a climate attachment is absent.
        var layer = Geology.region(level).environment(pos.getX(), pos.getZ()).baseGroundwater();
        int x = pos.getX() & ~15, z = pos.getZ() & ~15;
        var adjusted = new net.dries007.tfc.fabric.world.chunkdata.LerpFloatLayer(
            adjustGroundwater(level, x, z, layer.value00()), adjustGroundwater(level, x, z + 15, layer.value01()),
            adjustGroundwater(level, x + 15, z, layer.value10()), adjustGroundwater(level, x + 15, z + 15, layer.value11()));
        return adjusted.getValue(u, v);
    }
    private static float adjustGroundwater(ServerLevel level, int x, int z, float base)
    {
        int height = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
        return base * net.minecraft.util.Mth.clampedMap(height, 73, 88, 1f, 0f);
    }
    public static float averageGroundwater(ServerLevel level, BlockPos pos)
    {
        if (!SurvivalWeather.managed(level)) return biomeRainfall(level, pos);
        return Math.clamp(baseGroundwater(level, pos) + Geology.climateAt(level, pos.getX(), pos.getZ()).rainfall(), 0f, 500f);
    }
    public static float instantGroundwater(ServerLevel level, BlockPos pos, long ticks, int daysInMonth)
    {
        if (!SurvivalWeather.managed(level)) return biomeRainfall(level, pos);
        return Math.clamp(baseGroundwater(level, pos) + SurvivalWeather.rainfall(level, pos, ticks, daysInMonth), 0f, 1000f);
    }
    public static float timeAverageGroundwater(ServerLevel level, BlockPos pos, long from, long to, int daysInMonth)
    {
        float sum = 0f;
        long delta = to - from;
        for (int i = 0; i < 4; i++) sum += instantGroundwater(level, pos, from + delta * i / 3, daysInMonth);
        return sum / 4f;
    }
    private static float biomeRainfall(ServerLevel level, BlockPos pos)
    {
        return level.getBiome(pos).value().getPrecipitationAt(pos, level.getSeaLevel()) == Biome.Precipitation.NONE ? 0f : 300f;
    }

    private static float biomeTemperature(ServerLevel level, BlockPos pos)
    {
        final Biome biome = level.getBiome(pos).value();
        return (((SurvivalBiomeAccessor) (Object) biome).tfc$getTemperature(pos, level.getSeaLevel()) - 0.15f) / 0.0217f;
    }

    public static float temperature(ServerLevel level, BlockPos pos)
    {
        if (level.dimension() != Level.OVERWORLD || !(level.getChunkSource().getGenerator() instanceof TFCChunkGenerator))
            return biomeTemperature(level, pos);
        final long seed = level.getSeed();
        final GeologyRegion region = Geology.region(level);
        final float average = Geology.climateAt(level, pos.getX(), pos.getZ()).temperature();
        final float scale = region.settings == null ? CalendarDate.TEMPERATURE_SCALE : region.settings.temperatureScale();
        return temperature(seed, pos, CalendarSystem.now(level), average, scale);
    }

    static float temperatureAt(ServerLevel level, BlockPos pos, long ticks, int daysInMonth)
    {
        if (!SurvivalWeather.managed(level)) return biomeTemperature(level, pos);
        final GeologyRegion region = Geology.region(level);
        final float scale = region.settings == null ? CalendarDate.TEMPERATURE_SCALE : region.settings.temperatureScale();
        return temperature(level.getSeed(), pos, new CalendarDate(ticks, daysInMonth), Geology.climateAt(level, pos.getX(), pos.getZ()).temperature(), scale);
    }

    public static float temperature(long seed, BlockPos pos, CalendarDate date, float annualMean)
    {
        return temperature(seed, pos, date, annualMean, CalendarDate.TEMPERATURE_SCALE);
    }

    private static float temperature(long seed, BlockPos pos, CalendarDate date, float annualMean, float scale)
    {
        return temperatureClimateSeed(WeatherSchedule.climateSeed(seed), pos, date, annualMean, scale);
    }

    static float temperatureClimateSeed(long climateSeed, BlockPos pos, CalendarDate date, float annualMean, float scale)
    {
        return WeatherClimateMath.temperatureNoise(pos, date, annualMean, scale, WeatherClimateMath.dailyNoise(climateSeed, date.ticks() / CalendarDate.DAY));
    }


}
