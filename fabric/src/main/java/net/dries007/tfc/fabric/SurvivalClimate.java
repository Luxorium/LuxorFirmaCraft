/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

/** The temperature portion of OverworldClimateModel, in degrees Celsius. */
public final class SurvivalClimate
{
    private static final float SEA_LEVEL = 63f;

    public static float temperature(ServerLevel level, BlockPos pos)
    {
        final long seed = level.getSeed();
        final float average = Geology.climateAt(seed, pos.getX(), pos.getZ()).temperature();
        return temperature(seed, pos, CalendarSystem.now(level), average);
    }

    public static float temperature(long seed, BlockPos pos, CalendarDate date, float annualMean)
    {
        final int y = pos.getY();
        if (y <= 0) return 15f + (annualMean - 15f) * ((y + 64) / 64f);
        final float month = date.monthlyTemperature(pos.getZ());
        final float monthInfluence = Math.min(1f, y / SEA_LEVEL);
        final float dayInfluence = Math.max(0f, monthInfluence * 3f - 2f);
        final float elevation = Math.clamp((y - SEA_LEVEL) * 0.16225f, 0f, 17.822f);
        final float daily = dayInfluence > 0 ? dailyTemperature(seed, pos.getZ(), date) : 0;
        return annualMean - elevation + month * monthInfluence + daily * dayInfluence;
    }

    private static float dailyTemperature(long seed, int z, CalendarDate date)
    {
        final long climateSeed = LinearCongruentialGenerator.next(seed, 719283741234L);
        final var random = new XoroshiroRandomSource(LinearCongruentialGenerator.next(date.totalDays(), climateSeed), 1986239412341L);
        final float time = solarTime(z, date);
        final float hour = time < 0.5f ? time * 4f - 1f : 3f - time * 4f;
        return ((random.nextFloat() - random.nextFloat()) + 0.3f * hour) * 3f;
    }

    // SolarCalculator.getSunBasedDayTime maps sunrise to 0, noon to 0.25, sunset to 0.5, midnight to 0.75.
    private static float solarTime(int z, CalendarDate date)
    {
        final double section = (z - 0.5 * CalendarDate.TEMPERATURE_SCALE) / (4 * CalendarDate.TEMPERATURE_SCALE);
        final double latitude = -Math.PI / 2 * (Math.abs(4 * section + 1 - 4 * Math.floor(section + 0.75)) - 1);
        final double declination = Math.toRadians(23.44) * Math.sin(Math.TAU * (284d / 365 + date.fractionOfYear()));
        final double base = Math.sin(latitude) * Math.sin(declination);
        final double range = Math.cos(latitude) * Math.cos(declination);
        final double angle = Math.TAU * (0.5 - date.fractionOfDay());
        // Elevation above the horizon is pi/2 minus the zenith angle.
        final double elevation = Math.asin(Math.clamp(base + range * Math.cos(angle), -1d, 1d));
        final double extreme = Math.asin(Math.clamp(elevation >= 0 ? base + range : base - range, -1d, 1d));
        final double fraction = elevation / Math.max(1e-12, Math.abs(extreme));
        final double time = date.fractionOfDay() < 0.5f ? fraction / 4 : (2 - fraction) / 4;
        return (int) ((time < 0 ? time + 1 : time) * CalendarDate.DAY) / (float) CalendarDate.DAY;
    }
}
