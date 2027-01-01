/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.math.BigInteger;

/** Exact integer projections using the native clock's binary float rate. */
final class CalendarMath
{
    static long skip(long current, long ticks, float rate)
    {
        // Preserve ServerCalendar's single-precision addition while individual ticks are representable.
        // Past this point a float could lose time even when skipping zero ticks.
        final long limit = 1L << 24;
        if (current > -limit && current < limit && ticks > -limit && ticks < limit)
        {
            final float next = current + ticks / rate;
            if (Math.abs(next) < limit) return (long) next;
        }
        return Math.addExact(current, scale(ticks, rate, true));
    }

    static long scale(long ticks, float rate, boolean divide)
    {
        if (!Float.isFinite(rate) || rate <= 0f) throw new ArithmeticException("Invalid clock rate: " + rate);
        int bits = Float.floatToRawIntBits(rate);
        int encodedExponent = bits >>> 23 & 0xff;
        int significand = bits & 0x7fffff;
        if (encodedExponent != 0) significand |= 0x800000;
        int exponent = encodedExponent == 0 ? -149 : encodedExponent - 150;
        BigInteger numerator = BigInteger.valueOf(ticks);
        BigInteger denominator = BigInteger.ONE;
        if (divide)
        {
            denominator = BigInteger.valueOf(significand);
            if (exponent < 0) numerator = numerator.shiftLeft(-exponent);
            else denominator = denominator.shiftLeft(exponent);
        }
        else
        {
            numerator = numerator.multiply(BigInteger.valueOf(significand));
            if (exponent < 0) denominator = denominator.shiftLeft(-exponent);
            else numerator = numerator.shiftLeft(exponent);
        }
        return numerator.divide(denominator).longValueExact();
    }
}
