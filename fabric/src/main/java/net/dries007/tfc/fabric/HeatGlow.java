/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

/** Hot items light up. They are fully bright from 400 degrees. */
final class HeatGlow
{
    static int level(float temperature) { return Math.clamp(Math.round(15f * temperature / 400f), 0, 15); }

    /** Raises packed block and sky light to at least the given level. */
    static int light(int packed, int level)
    {
        final int glow = level << 4;
        return Math.max(packed >>> 16, glow) << 16 | Math.max(packed & 0xffff, glow);
    }

    private HeatGlow() {}
}
