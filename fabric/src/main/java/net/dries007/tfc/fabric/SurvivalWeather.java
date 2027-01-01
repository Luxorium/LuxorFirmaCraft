/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec2;
import net.dries007.tfc.fabric.config.SurvivalConfig;

/** Deterministic upstream weather schedule and per-level weather switch. */
public final class SurvivalWeather
{
    private static final long WIND_SALT = 129341623413L;
    private static final AttachmentType<Boolean> ENABLED = AttachmentRegistry.createPersistent(LFC.id("weather_enabled"), Codec.BOOL);
    private static final TagKey<Biome> PREDICTABLE = TagKey.create(Registries.BIOME, LFC.id("has_predictable_winds"));

    public static void register()
    {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            ServerLevel level = server.overworld();
            if (!managed(level)) return;
            AttachmentTarget target = (AttachmentTarget) level;
            if (!target.hasAttached(ENABLED))
            {
                var saved = LegacyCalendar.readLegacyWeather(server.getWorldPath(LevelResource.ROOT));
                target.setAttached(ENABLED, saved.orElse(true));
                saved.ifPresent(value -> LFC.LOGGER.info("Imported legacy TFC weatherEnabled={}", value));
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> WeatherSchedule.clear());
    }

    public static boolean managed(ServerLevel level)
    {
        return ClimateModels.get(level) instanceof ClimateModels.Overworld;
    }
    public static boolean enabled(ServerLevel level) { return ((AttachmentTarget) level).getAttachedOrElse(ENABLED, true); }
    public static void setEnabled(ServerLevel level, boolean enabled)
    {
        ((AttachmentTarget) level).setAttached(ENABLED, enabled);
        for (var player : level.players()) WeatherClientClimate.syncPlayer(player);
    }

    public static float rain(long worldSeed, long calendarTicks) { return WeatherSchedule.rain(worldSeed, calendarTicks); }
    public static boolean thunder(long worldSeed, long calendarTicks) { return WeatherSchedule.thunder(worldSeed, calendarTicks); }

    public static float rainfall(ServerLevel level, BlockPos pos, long calendarTicks, int daysInMonth)
    {
        return ClimateModels.get(level).rainfall(level, pos, calendarTicks, daysInMonth);
    }

    public static boolean precipitating(float rain, float rainfall)
    { return rain - Mth.clampedMap(rainfall, 0f, 500f, 1f, 0f) > 0f; }

    /** Called at the native weather tick; vanilla retains interpolation and broadcasts. */
    public static void prepare(ServerLevel level)
    {
        if (!managed(level) || !level.canHaveWeather()) return;
        long ticks = CalendarSystem.now(level).ticks();
        boolean on = enabled(level);
        var weather = level.getWeatherData();
        boolean raining = on && rain(level.getSeed(), ticks) >= 0f;
        boolean thundering = on && thunder(level.getSeed(), ticks);
        if (weather.isRaining() != raining) weather.setRaining(raining);
        if (weather.isThundering() != thundering) weather.setThundering(thundering);
    }

    public static Biome.Precipitation precipitation(ServerLevel level, BlockPos pos)
    {
        if (!level.isRaining() || !level.canSeeSky(pos) || level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos).getY() > pos.getY())
            return Biome.Precipitation.NONE;
        CalendarDate date = CalendarSystem.now(level);
        float rain = enabled(level) ? rain(level.getSeed(), date.ticks()) : -1f;
        if (!precipitating(rain, rainfall(level, pos, date.ticks(), date.daysInMonth()))) return Biome.Precipitation.NONE;
        return SurvivalClimate.temperature(level, pos) > 0f ? Biome.Precipitation.RAIN : Biome.Precipitation.SNOW;
    }

    /** Upstream wind, including local precipitation and predictable ocean bands. */
    public static Vec2 wind(ServerLevel level, BlockPos pos, long calendarTicks, int daysInMonth)
    { return ClimateModels.get(level).wind(level, pos, calendarTicks, daysInMonth); }

    static Vec2 regionalWind(ServerLevel level, BlockPos pos, long calendarTicks, int daysInMonth)
    {
        if (pos.getY() < 57) return Vec2.ZERO;
        RandomSource random = WeatherSchedule.seeded(WeatherSchedule.climateSeed(level.getSeed()), calendarTicks / CalendarDate.DAY, WIND_SALT);
        boolean raining = precipitating(rain(level.getSeed(), calendarTicks), rainfall(level, pos, calendarTicks, daysInMonth));
        float intensity = ((float) random.nextGaussian() * .3f + .45f) * (raining ? .35f : .25f);
        if (intensity > .23f) intensity = random.nextFloat() * .75f + .25f;
        intensity = Math.clamp(intensity + Math.clamp(Mth.clampedMap((float) pos.getY(), 63f, 191f, 0f, .25f), 0f, 1f), 0f, 1f);
        if (level.getBiome(pos).is(PREDICTABLE))
        {
            // Prevailing directions use the world's daylight, even when querying another date's weather.
            long time = CalendarSystem.now(level).ticks();
            boolean day = Math.floorMod(Math.floorMod(time, CalendarDate.DAY) + 18_000, CalendarDate.DAY) < 12_000;
            long scale = SurvivalConfig.get().oceanWindScale(), z = pos.getZ();
            boolean odd = z < 0 ? z % (scale * 2) < scale : z % (scale * 2) > scale;
            float angle = day ? odd ? Mth.PI / 4 : 7 * Mth.PI / 4 : odd ? 5 * Mth.PI / 4 : 3 * Mth.PI / 4;
            angle += random.nextFloat() * .2f - .1f;
            return new Vec2(LegacyWorldgenMath.cos(angle), LegacyWorldgenMath.sin(angle)).scale(Math.max(intensity, .08f));
        }
        float angle = random.nextFloat() * Mth.TWO_PI;
        return new Vec2(LegacyWorldgenMath.cos(angle) * intensity, LegacyWorldgenMath.sin(angle) * intensity);
    }
}
