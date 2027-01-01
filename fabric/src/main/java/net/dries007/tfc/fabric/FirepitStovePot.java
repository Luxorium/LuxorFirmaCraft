/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

final class FirepitStovePot extends FirepitPot
{
    FirepitStovePot(Properties p) { super(p, true); registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    { super.createBlockStateDefinition(builder); builder.add(HORIZONTAL_FACING); }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    { return Shapes.or(Block.box(1, 0, 1, 15, 12, 15), Block.box(2, 12, 2, 14, 16, 14)); }
    @Override protected BlockState rotate(BlockState state, Rotation rotation)
    { return state.setValue(HORIZONTAL_FACING, rotation.rotate(state.getValue(HORIZONTAL_FACING))); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror)
    { return rotate(state, mirror.getRotation(state.getValue(HORIZONTAL_FACING))); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx)
    { return super.getStateForPlacement(ctx).setValue(HORIZONTAL_FACING, ctx.getHorizontalDirection().getOpposite()); }
}
