/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.carver;

import net.minecraft.world.level.levelgen.carver.WorldCarver;

public interface TFCConfiguredCarver extends WorldCarver
{
    CarverSettings settings();
}
