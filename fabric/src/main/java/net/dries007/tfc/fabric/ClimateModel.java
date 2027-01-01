/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Per-dimension server climate. Network codecs must not disclose a world's seed. */
public interface ClimateModel
{
    ClimateModelType<? extends ClimateModel> type();
    default float hemisphereScale() { return CalendarDate.TEMPERATURE_SCALE; }
    float averageTemperature(ServerLevel level, BlockPos pos);
    default float temperature(ServerLevel level, BlockPos pos, long ticks, int daysInMonth) { return averageTemperature(level, pos); }
    float averageRainfall(ServerLevel level, BlockPos pos);
    default float rainfallVariance(ServerLevel level, BlockPos pos) { return 0; }
    default float rainfall(ServerLevel level, BlockPos pos, long ticks, int daysInMonth) { return averageRainfall(level, pos); }
    default net.minecraft.world.phys.Vec2 wind(ServerLevel level, BlockPos pos, long ticks, int daysInMonth) { return net.minecraft.world.phys.Vec2.ZERO; }
    default float baseGroundwater(ServerLevel level, BlockPos pos) { return 0; }
    default float averageGroundwater(ServerLevel level, BlockPos pos) { return averageRainfall(level, pos); }
    default float groundwater(ServerLevel level, BlockPos pos, long ticks, int daysInMonth) { return rainfall(level, pos, ticks, daysInMonth); }
}
