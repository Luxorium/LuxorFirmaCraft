/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.MangroveRootsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/** Original TFC fluid states, retaining the earlier Fabric waterlogged property for saved chunks. */
final class TreeRoots extends Block implements WoodWater
{
    TreeRoots(Properties properties)
    {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FLUID, Content.EMPTY).setValue(BlockStateProperties.WATERLOGGED, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        super.createBlockStateDefinition(builder.add(FLUID, BlockStateProperties.WATERLOGGED));
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        return defaultBlockState().setValue(FLUID, WoodWater.of(context.getLevel().getFluidState(context.getClickedPos())));
    }

    @Override protected FluidState getFluidState(BlockState state)
    {
        if (state.getValue(FLUID) == Content.EMPTY && state.getValue(BlockStateProperties.WATERLOGGED)) return Fluids.WATER.getSource();
        return WoodWater.fluid(state);
    }

    @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    {
        return state.getFluidState().isEmpty() && WoodWater.of(fluid) != Content.EMPTY;
    }

    @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
    {
        if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
        if (!level.isClientSide())
        {
            level.setBlock(pos, state.setValue(FLUID, WoodWater.of(fluid)).setValue(BlockStateProperties.WATERLOGGED, false), UPDATE_ALL);
            level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        }
        return true;
    }

    @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    {
        final FluidState fluid = state.getFluidState();
        if (fluid.isEmpty()) return ItemStack.EMPTY;
        level.setBlock(pos, state.setValue(FLUID, Content.EMPTY).setValue(BlockStateProperties.WATERLOGGED, false), UPDATE_ALL);
        return new ItemStack(fluid.getType() == Fluids.WATER ? Items.WATER_BUCKET : LFC.item("bucket/salt_water"));
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        final FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
    }

    @Override protected boolean skipRendering(BlockState state, BlockState adjacent, Direction direction)
    {
        return direction.getAxis().isVertical() && (adjacent.getBlock() instanceof TreeRoots || adjacent.getBlock() instanceof MangroveRootsBlock);
    }
}
