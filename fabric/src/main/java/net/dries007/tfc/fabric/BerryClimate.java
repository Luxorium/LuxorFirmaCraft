/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.dries007.tfc.fabric.util.climate.ClimateRange;

final class BerryClimate
{

    static boolean suitable(ServerLevel level, String name, boolean tree, BlockPos stem, BlockPos root) // the temperature is taken at the stem's height
    {
        final ClimateRange range = ClimateRange.MANAGER.get(LFC.id("plant/" + name + (tree ? "_tree" : "_bush")));
        if (range == null) return true;
        final int hydration = SoilHydration.of(level, root, SoilHydration.rain(ClimateModels.get(level).averageRainfall(level, root)));
        final float temperature = ClimateModels.get(level).averageTemperature(level, stem);
        return range.checkBoth(hydration, temperature, false);
    }
}
