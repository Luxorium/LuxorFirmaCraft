/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Wrought stove shares the base firepit inventory and heat behavior. */
final class FirepitStove extends Firepit
{
    FirepitStove(Properties p) { super(p, true); registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    { super.createBlockStateDefinition(builder); builder.add(HORIZONTAL_FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx)
    { return super.getStateForPlacement(ctx).setValue(HORIZONTAL_FACING, ctx.getHorizontalDirection().getOpposite()); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, net.minecraft.core.BlockPos p, CollisionContext c)
    { return Block.box(1, 0, 1, 15, 12, 15); }
}
