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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class Krummholz extends Block implements FoliageBlock
{
    static final BooleanProperty TIP = BooleanProperty.create("tip");
    static final BooleanProperty BOTTOM = BooleanProperty.create("bottom");
    static final BooleanProperty SNOWY = BlockStateProperties.SNOWY;
    private static final VoxelShape NORMAL = box(6, 0, 6, 10, 16, 10);
    private static final VoxelShape TOP = box(6.5, 0, 6.5, 9.5, 12, 9.5);
    private static final VoxelShape SNOW = box(0, 0, 0, 16, 2, 16);

    Krummholz(Properties properties)
    {
        super(properties.mapColor(MapColor.PLANT).strength(8).sound(BlockSoundSets.WOOD).pushReaction(PushReaction.POPPED).ignitedByLava());
        registerDefaultState(defaultBlockState().setValue(TIP, false).setValue(BOTTOM, false).setValue(SNOWY, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(TIP, BOTTOM, SNOWY);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        return defaultBlockState().setValue(TIP, true).setValue(BOTTOM, !context.getLevel().getBlockState(context.getClickedPos().below()).is(this));
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        final BlockPos below = pos.below();
        final BlockState support = level.getBlockState(below);
        return support.is(this) || support.isFaceSturdy(level, below, Direction.UP);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        if (direction == Direction.DOWN)
        {
            if (!state.canSurvive(level, pos)) ticks.scheduleTick(pos, this, 1);
            else return state.setValue(BOTTOM, !neighbor.is(this));
        }
        else if (direction == Direction.UP) return state.setValue(TIP, !neighbor.is(this));
        return state;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!state.canSurvive(level, pos)) level.destroyBlock(pos, true);
    }

    @Override
    protected boolean isPathfindable(BlockState state, net.minecraft.world.level.pathfinder.PathComputationType type)
    {
        return false;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        final VoxelShape shape = state.getValue(TIP) ? TOP : NORMAL;
        return state.getValue(BOTTOM) && state.getValue(SNOWY) ? Shapes.or(shape, SNOW) : shape;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
        Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (!stack.is(Items.SNOW) || state.getValue(SNOWY)) return InteractionResult.PASS;
        if (level instanceof ServerLevel)
        {
            level.setBlock(pos, state.setValue(SNOWY, true), UPDATE_ALL);
            stack.consume(1, player);
        }
        return InteractionResult.SUCCESS;
    }
}
