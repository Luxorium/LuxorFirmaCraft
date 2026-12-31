/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
/** Cached deterministic segments from OverworldClimateModel. */
final class WeatherSchedule
{
    private static final long RAIN_LENGTH = 66_000L, THUNDER_LENGTH = 105_600L;
    private static final long RAIN_SALT = 8917234598231321L, RAIN_INTENSITY_SALT = 9797234798136713L;
    private static final long THUNDER_SALT = 9871293851234123L;
    private record Key(long seed, long segment) {}
    record RainSegment(int left, int length, float intensity) {}
    private record ThunderSegment(int left, int length) {}
    private static final Map<Key, RainSegment> RAIN = bounded();
    private static final Map<Key, ThunderSegment> THUNDER = bounded();

    private static <V> Map<Key, V> bounded()
    {
        return new LinkedHashMap<>(64, .75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Key, V> entry) { return size() > 128; }
        };
    }

    static long climateSeed(long worldSeed) { return LinearCongruentialGenerator.next(worldSeed, 719283741234L); }
    static RandomSource seeded(long climateSeed, long segment, long salt)
    { return new XoroshiroRandomSource(LinearCongruentialGenerator.next(segment, climateSeed), salt); }

    /** Identical to OverworldClimateModel.getRain; a negative value means dry. */
    static float rain(long worldSeed, long calendarTicks)
    {
        return rainFromClimateSeed(climateSeed(worldSeed), calendarTicks);
    }

    static float rainFromClimateSeed(long seed, long calendarTicks)
    {
        long id = Math.floorDiv(calendarTicks, RAIN_LENGTH);
        RainSegment data = segment(seed, id);
        long position = Math.floorMod(calendarTicks, RAIN_LENGTH);
        if (position < data.left() || position > data.left() + data.length()) return -1f;
        int half = data.length() / 2;
        float time = 1f - Math.abs((data.left() + half) - position) / (float) half;
        return .5f * (data.intensity() + time);
    }

    static RainSegment segment(long seed, long id)
    {
        synchronized (RAIN) { return RAIN.computeIfAbsent(new Key(seed, id), key -> rainSegment(key.seed(), key.segment())); }
    }

    static float evaluate(RainSegment data, long calendarTicks)
    {
        long position = Math.floorMod(calendarTicks, RAIN_LENGTH);
        if (position < data.left() || position > data.left() + data.length()) return -1f;
        int half = data.length() / 2;
        float time = 1f - Math.abs((data.left() + half) - position) / (float) half;
        return .5f * (data.intensity() + time);
    }

    private static RainSegment rainSegment(long seed, long id)
    {
        RandomSource next = seeded(seed, id + 1, RAIN_SALT);
        int nextLength = next.nextIntBetweenInclusive(12_000, 24_000);
        int nextLeft = (int) (next.nextFloat() * (RAIN_LENGTH - 12_000 - nextLength));
        int boundaryRight = Math.min(0, 12_000 - nextLeft);
        RandomSource current = seeded(seed, id, RAIN_SALT);
        int length = current.nextIntBetweenInclusive(12_000, 24_000);
        int left = (int) (current.nextFloat() * (RAIN_LENGTH - boundaryRight - nextLength));
        return new RainSegment(left, length, seeded(seed, id, RAIN_INTENSITY_SALT).nextFloat());
    }

    static boolean thunder(long worldSeed, long calendarTicks)
    {
        long seed = climateSeed(worldSeed), id = Math.floorDiv(calendarTicks, THUNDER_LENGTH);
        ThunderSegment data;
        synchronized (THUNDER) { data = THUNDER.computeIfAbsent(new Key(seed, id), key -> thunderSegment(key.seed(), key.segment())); }
        long position = Math.floorMod(calendarTicks, THUNDER_LENGTH);
        return position >= data.left() && position <= data.left() + data.length();
    }

    private static ThunderSegment thunderSegment(long seed, long id)
    {
        RandomSource random = seeded(seed, id, THUNDER_SALT);
        int length = random.nextIntBetweenInclusive(3_600, 15_600);
        return new ThunderSegment(random.nextInt((int) THUNDER_LENGTH - length), length);
    }

    /** One day in ten is foggy, by a random amount. */
    static float fog(long seed, long day)
    {
        final RandomSource random = seeded(seed, day, 129341623413L);
        return random.nextInt(10) != 0 ? 0 : random.nextFloat();
    }

    static void clear() { synchronized (RAIN) { RAIN.clear(); } synchronized (THUNDER) { THUNDER.clear(); } }
}
