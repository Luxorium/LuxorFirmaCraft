/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class Sapling extends WildPlant implements EntityBlock
{
    static BlockEntityType<Data> type;
    private final String species;
    private final long growthTicks;
    long growthTicks() { return growthTicks; }

    Sapling(Properties properties, String species)
    {
        super(properties, species);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.STAGE, 0));
        this.species = species;
        final int days = switch (species)
        {
            case "acacia", "willow" -> 11;
            case "aspen", "blackwood", "mangrove", "rosewood", "sycamore" -> 8;
            case "hickory", "oak" -> 10;
            case "sequoia" -> 18;
            default -> 7;
        };
        growthTicks = (long) days * CalendarDate.DAY;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(BlockStateProperties.STAGE);
    }

    @Override
    protected boolean canSurvive(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos)
    {
        final BlockState below = level.getBlockState(pos.below());
        return super.canSurvive(state, level, pos) || below.is(net.minecraft.world.level.block.Blocks.FARMLAND)
            || "palm".equals(species) && below.is(net.minecraft.tags.BlockTags.SAND);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state)
    {
        return new Data(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack)
    {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Data data)
            data.reset(server);
        super.setPlacedBy(level, pos, state, placer, stack);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (level.getMaxLocalRawBrightness(pos.above()) < 9 || random.nextInt(7) != 0
            || !level.hasChunksAt(pos.offset(-1, 0, -1), pos.offset(1, 0, 1))) return;
        if (level.getBlockEntity(pos) instanceof Data data && data.elapsed(level) > growthTicks)
            ForestTrees.grow(species, level, pos, random);
    }

    static final class Data extends BlockEntity
    {
        private long lastUpdate = Integer.MIN_VALUE;

        Data(BlockPos pos, BlockState state) { super(type, pos, state); }

        void reset(ServerLevel level)
        {
            lastUpdate = CalendarSystem.playerTicks(level);
            setChanged();
        }

        long elapsed(ServerLevel level) { return CalendarSystem.playerTicks(level) - lastUpdate; }

        @Override
        protected void saveAdditional(ValueOutput output)
        {
            super.saveAdditional(output);
            output.putLong("tick", lastUpdate);
        }

        @Override
        protected void loadAdditional(ValueInput input)
        {
            super.loadAdditional(input);
            lastUpdate = input.getLongOr("tick", Integer.MIN_VALUE);
        }
    }
}
