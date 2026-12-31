package net.dries007.tfc.fabric;

/** Numerical operations used by the original TFC world generator. */
public final class LegacyWorldgenMath
{
    private static final float[] SIN = new float[65536];

    static
    {
        for (int i = 0; i < SIN.length; i++)
        {
            SIN[i] = (float) Math.sin((double) i * Math.PI * 2.0 / 65536.0);
        }
    }

    private static final ThreadLocal<Boolean> CARVING = ThreadLocal.withInitial(() -> false);

    /** True while this thread carves TFC terrain with the engine's cave and canyon shapes. */
    public static boolean carving() { return CARVING.get(); }

    static void carving(boolean active) { CARVING.set(active); }

    public static float sin(float value)
    {
        return SIN[(int) (value * 10430.378F) & 65535];
    }

    public static float cos(float value)
    {
        return SIN[(int) (value * 10430.378F + 16384.0F) & 65535];
    }

    public static int clamp(int value, int min, int max)
    {
        return Math.min(Math.max(value, min), max);
    }

    public static long clamp(long value, long min, long max)
    {
        return Math.min(Math.max(value, min), max);
    }

    public static float clamp(float value, float min, float max)
    {
        return value < min ? min : Math.min(value, max);
    }

    public static double clamp(double value, double min, double max)
    {
        return value < min ? min : Math.min(value, max);
    }

    private LegacyWorldgenMath() {}
}
