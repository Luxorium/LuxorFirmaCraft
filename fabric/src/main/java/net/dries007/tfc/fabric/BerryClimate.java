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
        final int hydration = SoilHydration.of(level, root, SoilHydration.rain(Geology.climateAt(level, root.getX(), root.getZ()).rainfall()));
        final float temperature = SurvivalClimate.averageTemperature(stem.getY(), Geology.climateAt(level, stem.getX(), stem.getZ()).temperature());
        return range.checkBoth(hydration, temperature, false);
    }
}
