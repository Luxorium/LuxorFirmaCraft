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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.Orientation;

final class StoneRaw extends RotatedPillarBlock
{
    StoneRaw(Properties properties)
    {
        super(properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved)
    {
        if (level instanceof ServerLevel server && old.getBlock() != this)
        {
            server.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, Orientation orientation, boolean moved)
    {
        if (level instanceof ServerLevel server)
        {
            server.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        for (Direction direction : Direction.values())
        {
            final BlockPos adjacent = pos.relative(direction);
            if (!level.getBlockState(adjacent).getCollisionShape(level, adjacent).isEmpty())
            {
                return;
            }
        }
        if (level.removeBlock(pos, false))
        {
            popResource(level, pos, new ItemStack(this));
        }
    }
}
