/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.stream.Stream;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;


public class NoSolidNeighborsPlacement implements PortPlacement
{
    public static final MapCodec<NoSolidNeighborsPlacement> CODEC = MapCodec.unit(new NoSolidNeighborsPlacement());

    @Override
    public Stream<BlockPos> getPositions(PlacementContext context, RandomSource random, BlockPos pos)
    {
        return !hasNoSolidNeighbors(context, pos) ? Stream.of(pos) : Stream.empty();
    }

    @Override
    public MapCodec<NoSolidNeighborsPlacement> codec()
    {
        return CODEC;
    }

    private boolean hasNoSolidNeighbors(PlacementContext level, BlockPos pos)
    {
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (Direction dir : Direction.Plane.HORIZONTAL)
        {
            if (!isNonSolid(level, cursor.setWithOffset(pos, dir)))
            {
                return true;
            }
        }
        return false;
    }

    private boolean isNonSolid(PlacementContext level, BlockPos pos)
    {
        final BlockState state = level.getBlockState(pos);
        return ForestTrees.worldgenReplaceable(state) || state.is(PlacementAdapters.SNOW_PILE);
    }
}
