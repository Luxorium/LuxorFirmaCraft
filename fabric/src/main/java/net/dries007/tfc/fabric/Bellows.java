/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED;

final class Bellows extends Block
{
    private static final SoundEvent BLOW = SoundEvent.createVariableRangeEvent(LFC.id("block.bellows.blow"));

    static void register()
    {
        Registry.register(BuiltInRegistries.SOUND_EVENT, LFC.id("block.bellows.blow"), BLOW);
        LFC.block("bellows", Bellows::new);
    }

    Bellows(Properties properties)
    {
        super(properties.strength(1f).sound(BlockSoundSets.WOOD).noOcclusion());
        registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.NORTH).setValue(POWERED, false));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        final Direction direction = context.getHorizontalDirection();
        final boolean shifting = context.getPlayer() != null && context.getPlayer().isShiftKeyDown();
        return defaultBlockState().setValue(HORIZONTAL_FACING, shifting ? direction : direction.getOpposite());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(HORIZONTAL_FACING, POWERED);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
    {
        if (level instanceof ServerLevel server && !state.getValue(POWERED) && level.mayInteract(player, pos))
        {
            final BlockPos target = pos.relative(state.getValue(HORIZONTAL_FACING));
            if (server.getBlockEntity(target) instanceof FirepitData firepit) firepit.intakeAir();
            level.setBlock(pos, state.setValue(POWERED, true), UPDATE_CLIENTS);
            level.scheduleTick(pos, this, 20);
            level.playSound(null, pos, BLOW, SoundSource.BLOCKS, 1f, 1f);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        level.setBlock(pos, state.setValue(POWERED, false), UPDATE_CLIENTS);
    }
}
