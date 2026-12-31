/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class StoneLoose extends Block implements SimpleWaterloggedBlock
{
    static final IntegerProperty COUNT = IntegerProperty.create("count", 1, 3);
    static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    private static final VoxelShape ONE = box(5, 0, 5, 11, 2, 11);
    private static final VoxelShape TWO = box(2, 0, 2, 14, 2, 14);
    private static final VoxelShape THREE = box(5, 0, 5, 11, 4, 11);

    StoneLoose(Properties properties)
    {
        super(properties.strength(0.05f, 0).noCollision());
        registerDefaultState(defaultBlockState().setValue(COUNT, 1).setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(COUNT, WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        return defaultBlockState().setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).isSourceOfType(Fluids.WATER));
    }

    @Override
    protected FluidState getFluidState(BlockState state)
    {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource() : super.getFluidState(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction facing, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        if (state.getValue(WATERLOGGED))
        {
            ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return state.canSurvive(level, pos) ? state : Blocks.AIR.defaultBlockState();
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        final BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP, state.getValue(COUNT) == 1 ? SupportType.CENTER : SupportType.FULL);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        if (stack.getItem() != asItem())
        {
            return collect(state, level, pos, player);
        }
        final int count = state.getValue(COUNT);
        if (hand == InteractionHand.MAIN_HAND && count < 3)
        {
            final BlockState larger = state.setValue(COUNT, count + 1);
            if (larger.canSurvive(level, pos) && level.setBlock(pos, larger, UPDATE_ALL))
            {
                final BlockSoundSet sounds = state.getSounds(level);
                sounds.placeSound().ifPresent(sound -> level.playSound(player, pos, sound.value(), SoundSource.BLOCKS, (sounds.volume() + 1) / 2, sounds.pitch() * 0.8f));
                stack.consume(1, player);
                return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        return collect(state, level, pos, player);
    }

    private InteractionResult collect(BlockState state, Level level, BlockPos pos, Player player)
    {
        if (level instanceof ServerLevel server && server.mayInteract(player, pos) && server.removeBlock(pos, false) && !player.isCreative())
        {
            for (ItemStack drop : getDrops(state, server, pos, null, player, ItemStack.EMPTY))
            {
                player.getInventory().placeItemBackInInventory(drop, Prediction.SERVER_ONLY);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        return switch (state.getValue(COUNT))
        {
            case 1 -> ONE;
            case 2 -> TWO;
            default -> THREE;
        };
    }
}
