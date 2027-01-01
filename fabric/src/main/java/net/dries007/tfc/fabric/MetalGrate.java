/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;

// TFC grates and aqueducts accept the same four liquids and tick the contained fluid.
final class MetalGrate extends StoneFluidBlock
{
    MetalGrate(Properties p, MapColor color)
    {
        super(p.mapColor(color).instrument(NoteBlockInstrument.IRON_XYLOPHONE).requiresCorrectToolForDrops()
            .strength(5, 6).sound(BlockSoundSets.COPPER_GRATE).noOcclusion()
            .isValidSpawn((s, l, pos, e) -> false).isRedstoneConductor((s, l, pos) -> false)
            .isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos, context) -> false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(AQUEDUCT_FLUID);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        final var state = fillForPlacement(defaultBlockState(), context.getLevel().getFluidState(context.getClickedPos()));
        return state == null ? defaultBlockState() : state;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        final var fluid = state.getFluidState();
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
    }
}
