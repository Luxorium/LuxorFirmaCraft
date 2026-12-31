/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class WoodSupport extends Block implements WoodWater
{
    private static final TagKey<Block> BEAMS = TagKey.create(Registries.BLOCK, LFC.id("support_beams"));
    private static final Map<Direction, BooleanProperty> CONNECTIONS = Map.of(
        Direction.NORTH, BlockStateProperties.NORTH, Direction.EAST, BlockStateProperties.EAST,
        Direction.SOUTH, BlockStateProperties.SOUTH, Direction.WEST, BlockStateProperties.WEST);
    private final boolean horizontal;

    WoodSupport(Properties properties, boolean horizontal)
    {
        super(properties);
        this.horizontal = horizontal;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.NORTH, false).setValue(BlockStateProperties.EAST, false)
            .setValue(BlockStateProperties.SOUTH, false).setValue(BlockStateProperties.WEST, false).setValue(WoodWater.FLUID, WoodWater.Content.EMPTY));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH,
            BlockStateProperties.WEST, WoodWater.FLUID);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        final Level level = context.getLevel();
        final BlockPos pos = context.getClickedPos();
        BlockState state = defaultBlockState().setValue(WoodWater.FLUID, WoodWater.of(level.getFluidState(pos)));
        for (Direction direction : Direction.Plane.HORIZONTAL)
            state = state.setValue(CONNECTIONS.get(direction), level.getBlockState(pos.relative(direction)).is(BEAMS));
        return state;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        if (!horizontal)
        {
            final BlockPos below = pos.below();
            final BlockState support = level.getBlockState(below);
            return support.is(BEAMS) || support.isFaceSturdy(level, below, Direction.UP, SupportType.CENTER);
        }
        for (Direction direction : Direction.Plane.HORIZONTAL)
            if (distance(direction, level, pos) > 0 && level.getBlockState(pos.relative(direction.getOpposite())).is(BEAMS)) return true;
        return false;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        final FluidState fluid = WoodWater.fluid(state);
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        if (direction.getAxis().isHorizontal())
        {
            state = state.setValue(CONNECTIONS.get(direction), neighbor.is(BEAMS));
            if (horizontal && (!neighbor.is(BEAMS) || !level.getBlockState(pos.relative(direction.getOpposite())).is(BEAMS))
                && (!level.getBlockState(pos.relative(direction.getClockWise())).is(BEAMS)
                    || !level.getBlockState(pos.relative(direction.getCounterClockWise())).is(BEAMS)))
                return state.getFluidState().createLegacyBlock();
        }
        else if (!horizontal && direction == Direction.DOWN && !canSurvive(state, level, pos))
            return state.getFluidState().createLegacyBlock();
        return state;
    }

    @Override
    protected FluidState getFluidState(BlockState state)
    {
        return WoodWater.fluid(state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        VoxelShape shape = horizontal ? box(5, 10, 5, 11, 16, 11) : box(5, 0, 5, 11, 16, 11);
        if (state.getValue(BlockStateProperties.NORTH)) shape = Shapes.or(shape, box(5, 10, 0, 11, 16, 10));
        if (state.getValue(BlockStateProperties.SOUTH)) shape = Shapes.or(shape, box(5, 10, 11, 11, 16, 16));
        if (state.getValue(BlockStateProperties.EAST)) shape = Shapes.or(shape, box(11, 10, 5, 16, 16, 11));
        if (state.getValue(BlockStateProperties.WEST)) shape = Shapes.or(shape, box(0, 10, 5, 5, 16, 11));
        return shape;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack)
    {
        if (level.isClientSide() || placer == null) return;
        if (!horizontal)
        {
            if (stack.getCount() <= 2 || placer.isShiftKeyDown()) return;
            final BlockPos first = pos.above(), second = first.above();
            if (!emptyOrWater(level.getBlockState(first)) || !emptyOrWater(level.getBlockState(second)) || !level.getEntities(null, new AABB(first)).isEmpty()) return;
            level.setBlock(first, defaultBlockState().setValue(WoodWater.FLUID, WoodWater.of(level.getFluidState(first))), UPDATE_CLIENTS);
            if (level.getEntities(null, new AABB(second)).isEmpty())
            {
                level.setBlock(second, defaultBlockState().setValue(WoodWater.FLUID, WoodWater.of(level.getFluidState(second))), UPDATE_CLIENTS);
                stack.shrink(2);
            }
            else stack.shrink(1);
            return;
        }
        Direction direction = null;
        for (Direction check : Direction.Plane.HORIZONTAL)
            if (level.getBlockState(pos.relative(check)).is(BEAMS)) { direction = check.getOpposite(); break; }
        if (direction == null) return;
        final int count = distance(direction, level, pos);
        if (count == 0 || stack.getCount() < count) { level.destroyBlock(pos, true); return; }
        stack.shrink(count - 1);
        for (int i = 1; i < count; i++)
        {
            final BlockPos at = pos.relative(direction, i);
            final BlockState previous = level.getBlockState(at);
            if (!emptyOrWater(previous)) continue;
            level.setBlock(at, defaultBlockState().setValue(CONNECTIONS.get(direction), true).setValue(CONNECTIONS.get(direction.getOpposite()), true)
                .setValue(WoodWater.FLUID, WoodWater.of(previous.getFluidState())), UPDATE_CLIENTS);
        }
        // The intermediate blocks are placed without neighbor updates until the span is complete.
        for (int i = -1; i <= count; i++)
        {
            final BlockPos at = pos.relative(direction, i);
            BlockState connected = level.getBlockState(at);
            if (!(connected.getBlock() instanceof WoodSupport)) continue;
            for (Direction side : Direction.Plane.HORIZONTAL)
                connected = connected.setValue(CONNECTIONS.get(side), level.getBlockState(at.relative(side)).is(BEAMS));
            level.setBlock(at, connected, UPDATE_CLIENTS);
        }
    }

    private static boolean emptyOrWater(BlockState state)
    {
        return state.isAir() || (state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock && WoodWater.of(state.getFluidState()) != WoodWater.Content.EMPTY);
    }

    private static int distance(Direction direction, LevelReader level, BlockPos pos)
    {
        for (int i = 0; i < 5; i++)
        {
            final BlockState current = level.getBlockState(pos.relative(direction, i));
            if (!current.is(BEAMS) && !emptyOrWater(current)) return 0;
            if (level.getBlockState(pos.relative(direction, i + 1)).is(BEAMS)) return i + 1;
        }
        return 0;
    }
}
