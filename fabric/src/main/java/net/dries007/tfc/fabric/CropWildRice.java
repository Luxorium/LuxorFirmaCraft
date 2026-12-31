/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

final class CropWildRice extends WildPlant.Crop implements CropFreshWater
{
    CropWildRice(Properties p) { super(p); registerDefaultState(defaultBlockState().setValue(CropState.FLUID, CropState.Fluid.EMPTY)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { super.createBlockStateDefinition(b); b.add(CropState.FLUID); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    { return super.getStateForPlacement(context).setValue(CropState.FLUID, CropFreshWater.fresh(context.getLevel().getFluidState(context.getClickedPos())) ? CropState.Fluid.WATER : CropState.Fluid.EMPTY); }
    @Override protected FluidState getFluidState(BlockState state)
    { return state.getValue(CropState.FLUID) == CropState.Fluid.WATER ? Fluids.WATER.getSource() : Fluids.EMPTY.defaultFluidState(); }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    { return super.canSurvive(state, level, pos) && level.getFluidState(pos.above()).isEmpty(); }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side, BlockPos next, BlockState neighbor, RandomSource random)
    {
        if (!state.getFluidState().isEmpty()) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return super.updateShape(state, level, ticks, pos, side, next, neighbor, random);
    }
}
