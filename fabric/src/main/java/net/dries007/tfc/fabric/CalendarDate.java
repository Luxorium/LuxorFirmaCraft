/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.time.DayOfWeek;
import java.time.Month;

/** Calendar ticks are measured from midnight on January 1, 1000. */
public record CalendarDate(long ticks, int daysInMonth)
{
    public static final int HOUR = 1_000;
    public static final int DAY = 24 * HOUR;
    public static final int DEFAULT_MONTH_LENGTH = 8;
    public static final int TEMPERATURE_SCALE = 20_000;

    private static final float[] TEMPERATURE = {-1f, -0.866f, -0.5f, 0f, 0.5f, 0.866f, 1f, 0.866f, 0.5f, 0f, -0.5f, -0.866f};

    public CalendarDate
    {
        if (daysInMonth < 1 || daysInMonth > 1000)
        {
            throw new IllegalArgumentException("Expected 1 to 1000 days per month");
        }
    }

    public long monthTicks()
    {
        return (long) daysInMonth * DAY;
    }

    public long totalDays()
    {
        return Math.floorDiv(ticks, DAY);
    }

    public long year()
    {
        return 1000 + Math.floorDiv(ticks, 12 * monthTicks());
    }

    public Month month()
    {
        return Month.of(1 + Math.floorMod(Math.floorDiv(ticks, monthTicks()), 12));
    }

    public int day()
    {
        return 1 + Math.floorMod(totalDays(), daysInMonth);
    }

    public DayOfWeek weekday()
    {
        return DayOfWeek.of(1 + Math.floorMod(totalDays(), 7));
    }

    public int hour()
    {
        return Math.floorMod(ticks, DAY) / HOUR;
    }

    public int minute()
    {
        return 60 * Math.floorMod(ticks, HOUR) / HOUR;
    }

    public float fractionOfDay()
    {
        return (float) Math.floorMod(ticks, DAY) / DAY;
    }

    public float fractionOfMonth()
    {
        return (float) Math.floorMod(ticks, monthTicks()) / monthTicks();
    }

    public float fractionOfYear()
    {
        final long yearTicks = 12 * monthTicks();
        return (float) Math.floorMod(ticks, yearTicks) / yearTicks;
    }

    static boolean isSleepTime(long ticks)
    {
        final long dayTime = Math.floorMod(ticks, DAY);
        return dayTime >= 20 * HOUR || dayTime <= 5 * HOUR;
    }

    static long ticksUntilWake(long ticks)
    {
        // TFC rounds the elapsed fraction, which can stop one tick before 05:00.
        final float fraction = (float) Math.floorMod(ticks, DAY) / DAY;
        final float wake = 5f / 24f;
        return (long) (((wake > fraction ? wake : 1 + wake) - fraction) * DAY);
    }

    public Month localMonth(int z)
    {
        final int position = Math.floorMod(z - TEMPERATURE_SCALE / 2, 4 * TEMPERATURE_SCALE);
        return position > 2 * TEMPERATURE_SCALE ? month() : month().plus(6);
    }

    public Season season(int z)
    {
        return switch (localMonth(z))
        {
            case MARCH, APRIL, MAY -> Season.SPRING;
            case JUNE, JULY, AUGUST -> Season.SUMMER;
            case SEPTEMBER, OCTOBER, NOVEMBER -> Season.FALL;
            case DECEMBER, JANUARY, FEBRUARY -> Season.WINTER;
        };
    }

    /** TFC's seasonal change in Celsius relative to the local annual mean. */
    public float monthlyTemperature(int z)
    {
        final int month = month().ordinal();
        final float factor = TEMPERATURE[month] + fractionOfMonth() * (TEMPERATURE[(month + 1) % 12] - TEMPERATURE[month]);
        final float latitude = (z - TEMPERATURE_SCALE / 2f) / (4f * TEMPERATURE_SCALE);
        return -18f * factor * (Math.abs(4f * latitude + 1f - 4f * (float) Math.floor(latitude + 0.75f)) - 1f);
    }

    CalendarDate withMonthLength(int days)
    {
        final long months = Math.floorDiv(ticks, monthTicks());
        // ServerCalendar.setMonthLength expresses the position within the new month in hours.
        final double fraction = (float) Math.floorMod(ticks, monthTicks()) / monthTicks();
        final long first = Math.multiplyExact(months, (long) days * DAY);
        final long offset = (long) (fraction * days) * HOUR + Math.floorMod(ticks, DAY);
        return new CalendarDate(Math.addExact(first, offset), days);
    }

    public enum Season
    {
        SPRING, SUMMER, FALL, WINTER
    }
}
