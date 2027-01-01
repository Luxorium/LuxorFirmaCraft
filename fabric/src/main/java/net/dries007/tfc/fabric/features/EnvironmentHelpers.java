/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import net.dries007.tfc.fabric.WorldTypes;
import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;

final class EnvironmentHelpers
{
    static float adjustAvgTempForElev(int y, float averageTemp)
    {
        return y > BiomeNoise.SEA_LEVEL_Y ? averageTemp - Math.clamp((y - BiomeNoise.SEA_LEVEL_Y) * 0.16225f, 0, 17.822f) : averageTemp;
    }
    static boolean isWorldgenReplaceable(WorldGenLevel level, BlockPos pos) { return isWorldgenReplaceable(level.getBlockState(pos)); }
    static boolean isWorldgenReplaceable(BlockState state) { return WorldTypes.replaceable(state); }
    static boolean canPlaceBushOn(WorldGenLevel level, BlockPos pos)
    {
        final BlockState state = level.getBlockState(pos);
        return state.getFluidState().isEmpty() && isWorldgenReplaceable(state) && level.getBlockState(pos.below()).is(TFCTags.Blocks.BUSH_PLANTABLE_ON);
    }
    static boolean isOnSturdyFace(WorldGenLevel level, BlockPos pos)
    {
        final BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }
    private EnvironmentHelpers() {}
}
