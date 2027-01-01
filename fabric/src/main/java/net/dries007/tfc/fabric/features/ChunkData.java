/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import net.dries007.tfc.fabric.WorldTypes;
import net.dries007.tfc.fabric.world.chunkdata.ForestType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;

/** TFC's view of one chunk, answered from the port's saved climate and rock layers. */
public interface ChunkData
{
    static ChunkData get(WorldGenLevel level, BlockPos pos) { return WorldTypes.chunkData(level, pos.getX(), pos.getZ()); }
    static ChunkData get(WorldGenLevel level, ChunkPos pos) { return WorldTypes.chunkData(level, pos.getMinBlockX(), pos.getMinBlockZ()); }

    /** At sea level, without the correction for height. */
    float getAverageSeaLevelTemp(BlockPos pos);
    float getAverageRainfall(BlockPos pos);
    float getAverageGroundwater(BlockPos pos);
    float getRainVariance(BlockPos pos);
    ForestType getForestType();
    RockSettings getSurfaceRock(int x, int z);
    RockSettings getRock(int x, int y, int z);

    default ChunkData getRockData() { return this; }
    default RockSettings getRock(BlockPos pos) { return getRock(pos.getX(), pos.getY(), pos.getZ()); }
}
