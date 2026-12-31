/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

class WildPlant extends Block
{
    private final String species;
    private static final VoxelShape SHAPE = box(2, 0, 2, 14, 12, 14);

    WildPlant(Properties p, String species)
    {
        super(p.noCollision().noOcclusion().strength(0).sound(BlockSoundSets.GRASS).pushReaction(PushReaction.POPPED).randomTicks());
        this.species = species;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        return level.getBlockState(pos.below()).is(BlockTags.DIRT);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        return direction == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (species != null && random.nextInt(7) == 0 && level.getMaxLocalRawBrightness(pos.above()) >= 9)
            ForestTrees.grow(species, level, pos, random);
    }

    static final class Indicator extends WildPlant
    {
        private final boolean aquatic;

        Indicator(Properties p, boolean aquatic)
        {
            super(p, null);
            this.aquatic = aquatic;
        }

        @Override
        protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            final BlockPos below = pos.below();
            if (aquatic) return level.getFluidState(below).is(FluidTags.WATER);
            return level.getBlockState(below).is(Blocks.CLAY) || super.canSurvive(state, level, pos);
        }
    }

    static final class PampasGrass extends DoublePlantBlock
    {
        PampasGrass(Properties p)
        {
            super(p.noCollision().noOcclusion().strength(0).sound(BlockSoundSets.GRASS).pushReaction(PushReaction.POPPED));
        }

        @Override
        protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos)
        {
            return state.is(Blocks.CLAY) || state.is(BlockTags.DIRT);
        }
    }

    static final class Grass extends WildPlant
    {
        Grass(Properties p)
        {
            super(p.replaceable(), null);
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.AGE_3, 3));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(BlockStateProperties.AGE_3); }

        @Override
        protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            final int age = state.getValue(BlockStateProperties.AGE_3);
            if (age < 3 && random.nextInt(4) == 0)
                level.setBlock(pos, state.setValue(BlockStateProperties.AGE_3, age + 1), UPDATE_CLIENTS);
        }
    }

    static class Crop extends WildPlant
    {
        static final BooleanProperty MATURE = BooleanProperty.create("mature");

        Crop(Properties p)
        {
            super(p, null);
            registerDefaultState(defaultBlockState().setValue(MATURE, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(MATURE); }

        @Override
        protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            final boolean mature = WildCropSeason.isMature(CalendarSystem.now(level), pos);
            if (state.getValue(MATURE) != mature) level.setBlock(pos, state.setValue(MATURE, mature), UPDATE_CLIENTS);
            if (state.hasProperty(TallCrop.PART))
            {
                final BlockPos other = state.getValue(TallCrop.PART) == WildCropSeason.Part.TOP ? pos.below() : pos.above();
                final BlockState partner = level.getBlockState(other);
                if (partner.is(this) && partner.getValue(MATURE) != mature)
                    level.setBlock(other, partner.setValue(MATURE, mature), UPDATE_CLIENTS);
            }
        }
    }

    static final class TallCrop extends Crop
    {
        static final EnumProperty<WildCropSeason.Part> PART = EnumProperty.create("part", WildCropSeason.Part.class);

        TallCrop(Properties p)
        {
            super(p);
            registerDefaultState(defaultBlockState().setValue(PART, WildCropSeason.Part.BOTTOM));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            super.createBlockStateDefinition(builder);
            builder.add(PART);
        }

        @Override
        protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            if (state.getValue(PART) == WildCropSeason.Part.BOTTOM) return super.canSurvive(state, level, pos);
            final BlockState below = level.getBlockState(pos.below());
            return below.is(this) && below.getValue(PART) == WildCropSeason.Part.BOTTOM;
        }

        @Override
        protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            final WildCropSeason.Part part = state.getValue(PART);
            if (direction == (part == WildCropSeason.Part.BOTTOM ? Direction.UP : Direction.DOWN)
                && (!neighbor.is(this) || neighbor.getValue(PART) == part)) return Blocks.AIR.defaultBlockState();
            return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
        }

        @Override
        public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player)
        {
            if (level instanceof ServerLevel && player.isCreative() && state.getValue(PART) == WildCropSeason.Part.TOP)
            {
                final BlockState below = level.getBlockState(pos.below());
                if (below.is(this) && below.getValue(PART) == WildCropSeason.Part.BOTTOM)
                    level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SUPPRESS_DROPS);
            }
            return super.playerWillDestroy(level, pos, state, player);
        }
    }

    static final class Twig extends WildPlant
    {
        private static final VoxelShape SHAPE = box(2, 0, 2, 14, 2, 14);

        Twig(Properties p) { super(p, null); }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

        @Override
        protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            final BlockPos below = pos.below();
            return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
        {
            return useWithoutItem(state, level, pos, player, hit);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit)
        {
            if (level instanceof ServerLevel server && server.mayInteract(player, pos) && server.removeBlock(pos, false) && !player.isCreative())
            {
                for (ItemStack drop : getDrops(state, server, pos, null, player, ItemStack.EMPTY))
                    player.getInventory().placeItemBackInInventory(drop, Prediction.SERVER_ONLY);
            }
            return InteractionResult.SUCCESS;
        }
    }
}
