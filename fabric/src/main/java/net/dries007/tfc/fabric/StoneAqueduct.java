/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

final class StoneAqueduct extends StoneFluidBlock
{
    private static final VoxelShape[] SHAPES = new VoxelShape[16];
    private static final int FILL_DELAY = 20;
    private static final int DRAIN_DELAY = 5;

    static
    {
        final VoxelShape base = Shapes.or(box(0, 0, 0, 16, 10, 16),
            box(0, 10, 0, 4, 16, 4), box(12, 10, 0, 16, 16, 4),
            box(0, 10, 12, 4, 16, 16), box(12, 10, 12, 16, 16, 16));
        // Direction.get2DDataValue order is south, west, north, east.
        final VoxelShape[] sides = {box(4, 10, 12, 12, 16, 16), box(0, 10, 4, 4, 16, 12),
            box(4, 10, 0, 12, 16, 4), box(12, 10, 4, 16, 16, 12)};
        for (int i = 0; i < SHAPES.length; i++)
        {
            VoxelShape shape = base;
            for (int j = 0; j < sides.length; j++)
            {
                if ((i & (1 << j)) == 0) shape = Shapes.or(shape, sides[j]);
            }
            SHAPES[i] = shape;
        }
    }

    StoneAqueduct(Properties properties)
    {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH)
            .setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false).setValue(WEST, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(AQUEDUCT_FLUID, HORIZONTAL_FACING, NORTH, EAST, SOUTH, WEST);
    }

    private static BooleanProperty open(Direction direction)
    {
        return PipeBlock.PROPERTY_BY_DIRECTION.get(direction);
    }

    private static BlockState connect(LevelReader level, BlockPos pos, BlockState state)
    {
        for (Direction direction : Direction.Plane.HORIZONTAL)
            if (!level.hasChunkAt(pos.relative(direction))) return state;
        int count = 0;
        Direction last = Direction.NORTH;
        for (Direction direction : Direction.Plane.HORIZONTAL)
        {
            final boolean adjacent = level.getBlockState(pos.relative(direction)).getBlock() instanceof StoneAqueduct;
            state = state.setValue(open(direction), adjacent);
            if (adjacent)
            {
                count++;
                last = direction;
            }
        }
        return count == 1 ? state.setValue(open(last.getOpposite()), true) : state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        return connect(context.getLevel(), context.getClickedPos(), defaultBlockState());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        int shape = 0;
        for (Direction direction : Direction.Plane.HORIZONTAL)
        {
            if (state.getValue(open(direction))) shape |= 1 << direction.get2DDataValue();
        }
        return SHAPES[shape];
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved)
    {
        if (old.getBlock() != this) level.scheduleTick(pos, this, FILL_DELAY);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction facing, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        final FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        if (facing.getAxis().isVertical()) return state;

        final BlockState updated = connect(level, pos, state);
        if (updated != state || (fluid.isEmpty() ? state.getValue(open(facing)) : facing == state.getValue(HORIZONTAL_FACING)))
        {
            ticks.scheduleTick(pos, this, FILL_DELAY);
        }
        return updated;
    }

    private static Content source(LevelReader level, BlockPos pos, BlockState state, Direction direction)
    {
        if (!state.getValue(open(direction))) return Content.EMPTY;
        final BlockState neighbor = level.getBlockState(pos.relative(direction));
        if (neighbor.getBlock() instanceof StoneAqueduct)
        {
            final Direction opposite = direction.getOpposite();
            return neighbor.getValue(open(opposite)) && neighbor.getValue(HORIZONTAL_FACING) != opposite ? neighbor.getValue(AQUEDUCT_FLUID) : Content.EMPTY;
        }
        final FluidState fluid = neighbor.getFluidState();
        if (!fluid.isSource() && fluid.getAmount()!=8) return Content.EMPTY;
        final Content content=Content.of(fluid);
        // Upstream aqueducts have one fresh-water state; keep a river inlet fresh.
        return content.flow==null ? content : Content.WATER;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        // Keep a loaded aqueduct stable across chunk boundaries without loading neighbours.
        for (Direction direction : Direction.Plane.HORIZONTAL)
        {
            if (!level.hasChunkAt(pos.relative(direction)))
            {
                level.scheduleTick(pos, this, FILL_DELAY);
                return;
            }
        }
        final Content contents = state.getValue(AQUEDUCT_FLUID);
        if (contents != Content.EMPTY)
        {
            final Direction inlet = state.getValue(HORIZONTAL_FACING);
            if (source(level, pos, state, inlet) != contents)
            {
                for (Direction direction : Direction.Plane.HORIZONTAL)
                {
                    final BlockPos next = pos.relative(direction);
                    if (direction != inlet && level.getBlockState(next).getBlock() instanceof StoneAqueduct aqueduct)
                    {
                        level.scheduleTick(next, aqueduct, DRAIN_DELAY);
                    }
                }
                level.setBlock(pos, state.setValue(AQUEDUCT_FLUID, Content.EMPTY), UPDATE_ALL);
                level.scheduleTick(pos, this, FILL_DELAY);
            }
            return;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL)
        {
            final Content incoming = source(level, pos, state, direction);
            if (incoming != Content.EMPTY)
            {
                final BlockState filled = state.setValue(HORIZONTAL_FACING, direction).setValue(AQUEDUCT_FLUID, incoming);
                level.setBlock(pos, filled, UPDATE_ALL);
                final FluidState fluid = filled.getFluidState();
                level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
                for (Direction nextDirection : Direction.Plane.HORIZONTAL)
                {
                    final BlockPos next = pos.relative(nextDirection);
                    if (nextDirection != direction && level.getBlockState(next).getBlock() instanceof StoneAqueduct aqueduct)
                    {
                        level.scheduleTick(next, aqueduct, FILL_DELAY);
                    }
                }
                break;
            }
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved)
    {
        final FluidState fluid = level.getFluidState(pos);
        if (fluid.isSource() && fluid.getType() instanceof FlowingFluid flow && Content.of(fluid) == state.getValue(AQUEDUCT_FLUID))
        {
            level.setBlock(pos, flow.getFlowing(1).createLegacyBlock(), UPDATE_CLIENTS);
        }
    }

    @Override
    public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    {
        return state.getValue(AQUEDUCT_FLUID) == Content.LAVA ? ItemStack.EMPTY : super.pickupBlock(entity, level, pos, state);
    }

    private BlockState transform(BlockState state, UnaryOperator<Direction> transform)
    {
        BlockState result = state.setValue(HORIZONTAL_FACING, transform.apply(state.getValue(HORIZONTAL_FACING)));
        for (Direction direction : Direction.Plane.HORIZONTAL)
        {
            result = result.setValue(open(transform.apply(direction)), state.getValue(open(direction)));
        }
        return result;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation)
    {
        return transform(state, rotation::rotate);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror)
    {
        return transform(state, mirror::mirror);
    }
}
