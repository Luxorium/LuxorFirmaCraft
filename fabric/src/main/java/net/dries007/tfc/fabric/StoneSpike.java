/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class StoneSpike extends StoneFluidBlock
{
    static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    enum Part implements StringRepresentable
    {
        BASE(2), MIDDLE(4), TIP(6);

        final VoxelShape shape;

        Part(int inset)
        {
            shape = box(inset, 0, inset, 16 - inset, 16, 16 - inset);
        }

        @Override
        public String getSerializedName()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    StoneSpike(Properties properties)
    {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PART, Part.BASE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(PART, FLUID);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        return defaultBlockState().setValue(FLUID, Content.of(context.getLevel().getFluidState(context.getClickedPos())));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        return state.getValue(PART).shape;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type)
    {
        return false;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved)
    {
        if (level instanceof ServerLevel server)
        {
            server.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction facing, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        final FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        if (facing.getAxis().isVertical()) ticks.scheduleTick(pos, this, 1);
        return state;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (supported(state, level, pos, Direction.DOWN) || supported(state, level, pos, Direction.UP)) return;

        final FallingBlockEntity falling = FallingBlockEntity.fall(level, pos, state.setValue(FLUID, Content.EMPTY));
        falling.setHurtsEntities(2, 20);
        falling.disableDrop();
        if (!state.getFluidState().isEmpty())
        {
            level.setBlock(pos, state.getFluidState().createLegacyBlock(), UPDATE_ALL);
        }
    }

    private static boolean supported(BlockState state, ServerLevel level, BlockPos pos, Direction direction)
    {
        Part part = state.getValue(PART);
        for (BlockPos next = pos.relative(direction); level.isInsideBuildHeight(next); next = next.relative(direction))
        {
            final BlockState support = level.getBlockState(next);
            if (!(support.getBlock() instanceof StoneSpike))
            {
                return support.isFaceSturdy(level, next, direction.getOpposite());
            }
            if (support.getValue(PART).ordinal() > part.ordinal()) return false;
            part = support.getValue(PART);
        }
        return false;
    }
}
