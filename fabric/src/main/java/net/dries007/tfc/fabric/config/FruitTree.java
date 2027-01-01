/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.config;

public enum FruitTree
{
    CHERRY(8),
    GREEN_APPLE(10),
    LEMON(8),
    OLIVE(12),
    ORANGE(7),
    PEACH(11),
    PLUM(8),
    RED_APPLE(10);

    private final int ticks;
    FruitTree(int days) { ticks = days * 24000; }
    public int defaultTicksToGrow() { return ticks; }
}
