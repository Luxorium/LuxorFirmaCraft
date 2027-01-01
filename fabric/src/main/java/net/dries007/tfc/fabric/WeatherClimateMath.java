/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

/** Temperature arithmetic from the upstream OverworldClimateModel and SolarCalculator. */
final class WeatherClimateMath
{
    private static final float SEA_LEVEL = 63f;
    private static final float[] MONTHS = {-1f, -0.866f, -0.5f, 0f, 0.5f, 0.866f, 1f, 0.866f, 0.5f, 0f, -0.5f, -0.866f};
    static float temperatureNoise(BlockPos pos, CalendarDate date, float annualMean, float scale, float noise)
    {
        int y = pos.getY();
        if (y <= 0) return Mth.lerp((y + 64) / 64f, 15f, annualMean);
        float month = monthlyTemperature(pos.getZ(), date, scale);
        float daily = dailyTemperature(noise, pos.getZ(), date, scale);
        if (y > SEA_LEVEL)
            return annualMean - Math.clamp((y - SEA_LEVEL) * 0.16225f, 0f, 17.822f) + month + daily;
        float monthInfluence = y / SEA_LEVEL;
        float dailyInfluence = Math.clamp(monthInfluence * 3f - 2f, 0f, 1f);
        return annualMean + Mth.lerp(monthInfluence, 0f, month) + Mth.lerp(dailyInfluence, 0f, daily);
    }
    private static float triangle(float amplitude, float frequency, float value)
    { return amplitude * (Math.abs(4f * frequency * value + 1f - 4f * Mth.floor(frequency * value + .75f)) - 1f); }
    private static float monthlyTemperature(int z, CalendarDate date, float scale)
    {
        long monthTicks = (long)date.daysInMonth() * CalendarDate.DAY;
        int month = (int)((date.ticks() / monthTicks) % 12);
        if (month < 0 || month >= 12) month = 0;
        float fraction = (float)(date.ticks() % monthTicks) / monthTicks;
        float factor = Mth.lerp(fraction, MONTHS[month], MONTHS[(month + 1) % 12]);
        return factor * (scale == 0 ? 0 : triangle(-18f, 1f / (4f * scale), z - scale / 2f));
    }
    static float dailyNoise(long climateSeed, long day)
    {
        var random = new XoroshiroRandomSource(LinearCongruentialGenerator.next(day, climateSeed), 1986239412341L);
        return random.nextFloat() - random.nextFloat();
    }
    private static float dailyTemperature(float noise, int z, CalendarDate date, float scale)
    {
        float fractionOfYear = (float)(date.ticks() % (12L * date.daysInMonth() * CalendarDate.DAY)) / (12L * date.daysInMonth() * CalendarDate.DAY);
        float fractionOfDay = (float)(date.ticks() % CalendarDate.DAY) / CalendarDate.DAY;
        float time = sunBasedDayTime(z, scale, fractionOfYear, fractionOfDay) / 24000f;
        float hour = time < .5f ? Mth.map(time, 0f, .5f, -1f, 1f) : Mth.map(time, .5f, 1f, 1f, -1f);
        return (noise + .3f * hour) * 3f;
    }
    static int sunBasedDayTime(int z, float scale, float year, float day)
    {
        float zenith = zenith(z, scale, year, day);
        if (day < .5f)
            return zenith > Mth.HALF_PI ? (int)Mth.clampedMap(zenith, zenith(z, scale, year, 0f), Mth.HALF_PI, 18000, 24000)
                : (int)Mth.clampedMap(zenith, Mth.HALF_PI, zenith(z, scale, year, .5f), 0, 6000);
        return zenith < Mth.HALF_PI ? (int)Mth.clampedMap(zenith, zenith(z, scale, year, .5f), Mth.HALF_PI, 6000, 12000)
            : (int)Mth.clampedMap(zenith, Mth.HALF_PI, zenith(z, scale, year, 1f), 12000, 18000);
    }
    private static float zenith(int z, float scale, float year, float day)
    {
        double latitude = scale == 0 ? 0 : triangle(-Mth.HALF_PI, 1f / (4f * scale), z - .5f * scale);
        double declination = 23.44f * Mth.DEG_TO_RAD * LegacyWorldgenMath.sin(Mth.TWO_PI * (284f / 365f + year));
        double hourAngle = Mth.TWO_PI * (.5f - day);
        double sinL = Math.sin(latitude), cosL = org.joml.Math.cosFromSin(sinL, latitude);
        double sinD = Math.sin(declination), cosD = org.joml.Math.cosFromSin(sinD, declination);
        return (float)Math.acos(Math.clamp(sinL * sinD + cosL * cosD * Math.cos(hourAngle), -1, 1));
    }
    private WeatherClimateMath() {}
}
