/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.config;

public enum Wood
{
    ACACIA(11),
    ASH(7),
    ASPEN(8),
    BIRCH(7),
    BLACKWOOD(8),
    CHESTNUT(7),
    DOUGLAS_FIR(7),
    HICKORY(10),
    KAPOK(7),
    MANGROVE(8),
    MAPLE(7),
    OAK(10),
    PALM(7),
    PINE(7),
    ROSEWOOD(8),
    SEQUOIA(18),
    SPRUCE(7),
    SYCAMORE(8),
    WHITE_CEDAR(7),
    WILLOW(11);

    private final int ticks;
    Wood(int days) { ticks = days * 24000; }
    public int defaultTicksToGrow() { return ticks; }
}
