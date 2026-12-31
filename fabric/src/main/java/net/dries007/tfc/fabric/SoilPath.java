/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PathBlock;
import net.minecraft.world.level.block.state.BlockState;

final class SoilPath extends PathBlock
{
    private final Block dirt;

    SoilPath(Properties properties, Block dirt)
    {
        super(dirt, properties);
        this.dirt = dirt;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        final BlockState state = defaultBlockState();
        return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state
            : Block.pushEntitiesUp(state, dirt.defaultBlockState(), context.getLevel(), context.getClickedPos());
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!state.canSurvive(level, pos)) level.setBlockAndUpdate(pos, Block.pushEntitiesUp(state, dirt.defaultBlockState(), level, pos));
        else StoneSlide.trySlide(level, pos, state, random);
    }
}
