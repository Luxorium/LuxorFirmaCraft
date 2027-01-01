/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/** Positions of the sun, moon and stars by latitude, season and time of day, from the original SolarCalculator. */
public final class Solar
{
    /** Angle from straight up, and angle around the horizon, in radians. */
    record SkyPos(float zenith, float azimuth)
    {
        static SkyPos of(double zenith, double azimuth) { return new SkyPos((float) zenith, (float) azimuth); }
    }

    static final int MOON_ORBIT_TICKS = (int) (16.13 * CalendarDate.DAY);
    private static final double MOON_ORBIT_PHI = Math.tan(Mth.DEG_TO_RAD * (24.33 + 5.14));

    static double latitude(double z, float scale)
    {
        if (scale == 0) return 0;
        final float value = (float) (z - 0.5f * scale), frequency = 1f / (4f * scale);
        return 0f - Mth.HALF_PI * (Math.abs(4f * frequency * value + 1f - 4f * Mth.floor(frequency * value + 0.75f)) - 1f);
    }

    static SkyPos sun(double z, float scale, double year, double day)
    {
        final double latitude = latitude(z, scale);
        final double declination = 23.44f * Mth.DEG_TO_RAD * Math.sin(Mth.TWO_PI * (284f / 365f + year));
        final double hourAngle = Mth.TWO_PI * (0.5 - day);
        final double sinL = Math.sin(latitude), cosL = Math.cos(latitude), sinD = Math.sin(declination), cosD = Math.cos(declination);
        final double zenith = Math.acos(Math.clamp(sinL * sinD + cosL * cosD * Math.cos(hourAngle), -1, 1));
        final double azimuth = Math.acos(Math.clamp((sinD - Math.cos(zenith) * sinL) / (Math.sin(zenith) * cosL), -1, 1));
        return SkyPos.of(zenith, hourAngle < 0 ? azimuth : Mth.TWO_PI - azimuth);
    }

    static SkyPos moon(double z, float scale, double ticks)
    {
        final double moonAzimuth = Mth.TWO_PI * (ticks % MOON_ORBIT_TICKS) / MOON_ORBIT_TICKS;
        final double moonZenith = Mth.HALF_PI - Math.atan2(Math.cos(Mth.TWO_PI * ((ticks * 0.83) % MOON_ORBIT_TICKS) / MOON_ORBIT_TICKS) * MOON_ORBIT_PHI, 1);
        final double observerZenith = Mth.HALF_PI - latitude(z, scale), observerAzimuth = Mth.TWO_PI * (1 - (ticks % CalendarDate.DAY) / CalendarDate.DAY);
        final double delta = moonAzimuth - observerAzimuth;
        final double sinD = Math.sin(delta), cosD = Math.cos(delta), sinP = Math.sin(observerZenith), cosP = Math.cos(observerZenith),
            sinM = Math.sin(moonZenith), cosM = Math.cos(moonZenith);
        return SkyPos.of(Math.acos(Math.clamp(cosM * cosP + cosD * sinM * sinP, -1, 1)), Mth.PI - Math.atan2(sinM * sinD, cosD * cosP * sinM - cosM * sinP));
    }

    static SkyPos stars(double z, float scale, double year, double day)
    { return SkyPos.of(Mth.HALF_PI - latitude(z, scale), Mth.TWO_PI * Mth.frac(year + day + 0.5)); }

    static int moonPhase(long ticks)
    { return (int) Mth.clampedMap((float) ((ticks + MOON_ORBIT_TICKS / 8) % MOON_ORBIT_TICKS) / MOON_ORBIT_TICKS, 0, 1, 0, 7); }

    /** The overworld of a TFC world, where the sun depends on where you stand. */
    public static boolean managed(Level level)
    {
        return level instanceof ServerLevel server && level.dimension() == Level.OVERWORLD && server.getChunkSource().getGenerator() instanceof TFCChunkGenerator;
    }

    /** Time of day in ticks, where 0 is sunrise and 12,000 is sunset at this latitude and date. */
    static int dayTime(ServerLevel level, BlockPos pos)
    {
        final var region = Geology.region(level);
        final float scale = region.settings == null ? CalendarDate.TEMPERATURE_SCALE : region.settings.temperatureScale();
        final CalendarDate date = CalendarSystem.now(level);
        return WeatherClimateMath.sunBasedDayTime(pos.getZ(), scale, date.fractionOfYear(), Math.floorMod(date.ticks(), CalendarDate.DAY) / (float) CalendarDate.DAY);
    }

    private static float timeOfDay(ServerLevel level, BlockPos pos)
    {
        final double fraction = Mth.frac(dayTime(level, pos) / 24000.0 - 0.25);
        return (float) (fraction * 2 + 0.5 - Math.cos(fraction * Math.PI) / 2) / 3f;
    }

    /** From 0 in full daylight to 11 at night. Values below 4 count as day. */
    public static int skyDarken(ServerLevel level, BlockPos pos)
    { return (int) ((1 - (0.5 + 2 * Math.clamp(Math.cos(timeOfDay(level, pos) * Mth.TWO_PI), -0.25, 0.25))) * 11); }

    public static float sunAngle(ServerLevel level, BlockPos pos) { return timeOfDay(level, pos) * 360f; }

    private Solar() {}
}
