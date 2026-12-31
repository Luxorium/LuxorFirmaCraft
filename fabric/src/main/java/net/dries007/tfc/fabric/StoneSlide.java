/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;

class StoneSlide extends Block
{
    StoneSlide(Properties properties)
    {
        super(properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved)
    {
        if (level instanceof ServerLevel server && old.getBlock() != this)
        {
            server.scheduleTick(pos, this, 2);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, Orientation orientation, boolean moved)
    {
        if (level instanceof ServerLevel server)
        {
            server.scheduleTick(pos, this, 2);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!level.isInsideBuildHeight(pos.below())) return;
        BlockPos destination = pos;
        if (!FallingBlock.isFree(level.getBlockState(pos.below())))
        {
            if (level.getBlockState(pos.above()).isFaceSturdy(level, pos.above(), Direction.DOWN)) return;
            int supports = 0;
            int exits = 0;
            for (Direction side : Direction.Plane.HORIZONTAL)
            {
                final BlockPos adjacent = pos.relative(side);
                if (!level.isLoaded(adjacent)) return;
                final BlockState neighbor = level.getBlockState(adjacent);
                if (neighbor.isFaceSturdy(level, adjacent, side.getOpposite()))
                {
                    if (++supports >= 2) return;
                }
                else if (neighbor.isAir() && FallingBlock.isFree(level.getBlockState(adjacent.below())))
                {
                    if (random.nextInt(++exits) == 0) destination = adjacent;
                }
            }
            if (exits == 0 || !level.removeBlock(pos, false)) return;
        }
        FallingBlockEntity.fall(level, destination, state).setHurtsEntities(0.8f, 10);
    }
}
