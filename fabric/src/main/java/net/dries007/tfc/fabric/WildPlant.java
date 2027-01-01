/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

class WildPlant extends Block
{
    private static final TagKey<Block> BUSH_GROUND = TagKey.create(Registries.BLOCK, LFC.id("bush_plantable_on"));
    private static final TagKey<Block> NO_CREEP = TagKey.create(Registries.BLOCK, LFC.id("creeping_plant_not_plantable_on"));
    private static final TagKey<Block> CREEP_STONE = TagKey.create(Registries.BLOCK, LFC.id("creeping_stone_plantable_on"));
    private static final TagKey<Block> GRASS_GROUND = TagKey.create(Registries.BLOCK, LFC.id("grass_plantable_on"));
    private final String species;
    private static final VoxelShape SHAPE = box(2, 0, 2, 14, 16, 14);

    WildPlant(Properties p, String species)
    {
        this(p, species, false);
    }

    private WildPlant(Properties p, String species, boolean crop)
    {
        super(p.noCollision().noOcclusion().strength(crop ? 0.4f : 0).sound(crop ? BlockSoundSets.CROP : BlockSoundSets.GRASS).pushReaction(PushReaction.POPPED).randomTicks());
        this.species = species;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        final BlockState below = level.getBlockState(pos.below());
        return below.is(BUSH_GROUND);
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

    static final class FloatingFresh extends Block
    {
        FloatingFresh(Properties properties)
        {
            super(properties.noCollision().noOcclusion().replaceable().strength(0).sound(BlockSoundSets.GRASS).randomTicks().pushReaction(PushReaction.POPPED));
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.AGE_3, 0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(BlockStateProperties.AGE_3); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            final var fluid = GroundFluidBlock.Content.of(level.getFluidState(pos.below()));
            return fluid != null && fluid.fresh();
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            return direction == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return box(1, 1, 1, 15, 1.5, 15); }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            final int age = state.getValue(BlockStateProperties.AGE_3);
            if (random.nextDouble() < TFCConfig.SERVER.plantGrowthChance.get() && age < 3) level.setBlock(pos, state.setValue(BlockStateProperties.AGE_3, age + 1), UPDATE_ALL);
            PlantRegrowth.spreadFloating(state, level, pos, random);
        }
    }

    static final class Dry extends WildPlant
    {
        private static final TagKey<Block> DRY_GROUND = TagKey.create(Registries.BLOCK, LFC.id("dry_plant_plantable_on"));
        Dry(Properties p) { super(p.replaceable(), null); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            final BlockState below = level.getBlockState(pos.below());
            return below.is(DRY_GROUND);
        }
    }

    static class Grass extends WildPlant
    {
        Grass(Properties p)
        {
            super(p.replaceable(), null);
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.AGE_3, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(BlockStateProperties.AGE_3); }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        {
            return box(2, 0, 2, 14, 4 * (state.getValue(BlockStateProperties.AGE_3) + 1), 14);
        }

        @Override
        protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            final int age = state.getValue(BlockStateProperties.AGE_3);
            if (random.nextDouble() < TFCConfig.SERVER.plantGrowthChance.get() && age < 3)
            {
                state = state.setValue(BlockStateProperties.AGE_3, age + 1);
                level.setBlock(pos, state, UPDATE_ALL);
            }
            if (PlantRegrowth.canSpread(level, pos, random)) spread(state, level, pos, random);
        }

        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) { return level.getBlockState(pos.below()).is(GRASS_GROUND); }
        void spread(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            final BlockPos target = PlantRegrowth.spreadSelf(state, level, pos, random, 2, 2, 4);
            if (target != null) level.setBlock(target, state.setValue(BlockStateProperties.AGE_3, 0), UPDATE_ALL);
        }
    }

    static final class BeachGrass extends Grass
    {
        BeachGrass(Properties p) { super(p); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            return level.getBlockState(pos.below()).is(BlockTags.SAND);
        }
    }

    static class TallGrass extends Grass
    {
        static final EnumProperty<DoubleBlockHalf> PART = EnumProperty.create("part", DoubleBlockHalf.class);
        TallGrass(Properties p)
        {
            super(p);
            registerDefaultState(defaultBlockState().setValue(PART, DoubleBlockHalf.LOWER));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            super.createBlockStateDefinition(builder);
            builder.add(PART);
        }

        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            if (state.getValue(PART) == DoubleBlockHalf.LOWER) return super.canSurvive(state, level, pos);
            final BlockState below = level.getBlockState(pos.below());
            return below.is(this) && below.getValue(PART) == DoubleBlockHalf.LOWER;
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final BlockPos pos = context.getClickedPos();
            return context.getLevel().isInsideBuildHeight(pos.getY() + 1) && context.getLevel().getBlockState(pos.above()).canBeReplaced(context)
                ? defaultBlockState() : null;
        }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack)
        {
            level.setBlock(pos.above(), defaultBlockState().setValue(PART, DoubleBlockHalf.UPPER), UPDATE_ALL);
        }

        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            final DoubleBlockHalf part = state.getValue(PART);
            if (direction == (part == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN))
                return neighbor.is(this) && neighbor.getValue(PART) != part ? state : Blocks.AIR.defaultBlockState();
            return part == DoubleBlockHalf.LOWER ? super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random) : state;
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        {
            return state.getValue(PART) == DoubleBlockHalf.LOWER ? box(2, 0, 2, 14, 16, 14) : box(2, 0, 2, 14, 8, 14);
        }

        @Override void spread(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (state.getValue(PART) != DoubleBlockHalf.LOWER) return;
            final BlockPos target = PlantRegrowth.spreadSelf(state, level, pos, random, 2, 2, 4);
            if (target != null && PlantRegrowth.replaceable(level.getBlockState(target.above())))
            {
                final int age = random.nextInt(3) + 1;
                final BlockState lower = defaultBlockState().setValue(BlockStateProperties.AGE_3, age);
                level.setBlock(target, lower, UPDATE_CLIENTS);
                level.setBlock(target.above(), lower.setValue(PART, DoubleBlockHalf.UPPER), UPDATE_CLIENTS);
            }
        }

        @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player)
        {
            harvest(this, PART, level, pos, state, player);
            return super.playerWillDestroy(level, pos, state, player);
        }

        /** Breaking either half drops the lower one once, and nothing in creative mode. */
        static void harvest(Block block, EnumProperty<DoubleBlockHalf> property, Level level, BlockPos pos, BlockState state, Player player)
        {
            if (!(level instanceof ServerLevel)) return;
            final BlockPos lowerPos = state.getValue(property) == DoubleBlockHalf.UPPER ? pos.below() : pos;
            final BlockState lower = level.getBlockState(lowerPos);
            if (!lower.is(block) || lower.getValue(property) != DoubleBlockHalf.LOWER) return;
            if (!player.isCreative()) dropResources(lower, level, lowerPos, null, player, player.getMainHandItem());
            if (lowerPos.equals(pos)) return;
            level.setBlock(lowerPos, Blocks.AIR.defaultBlockState(), UPDATE_ALL | UPDATE_SUPPRESS_DROPS | UPDATE_KNOWN_SHAPE);
            level.levelEvent(null, net.minecraft.world.level.block.LevelEvent.PARTICLES_DESTROY_BLOCK, lowerPos, Block.getId(lower));
        }
        @Override public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, BlockEntity entity, ItemStack stack)
        {
            super.playerDestroy(level, player, pos, Blocks.AIR.defaultBlockState(), entity, stack);
        }
    }

    static final class Flowerbed extends WildPlant
    {
        Flowerbed(Properties p)
        {
            super(p.replaceable(), null);
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.AGE_3, 0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(BlockStateProperties.AGE_3); }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return box(0, 0, 0, 16, 3, 16); }
        @Override protected boolean canBeReplaced(BlockState state, BlockPlaceContext context)
        {
            if (!context.isSecondaryUseActive() && context.getItemInHand().is(asItem()) && state.getValue(BlockStateProperties.AGE_3) < 3) return true;
            return super.canBeReplaced(state, context);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final BlockState state = context.getLevel().getBlockState(context.getClickedPos());
            return state.is(this) ? state.setValue(BlockStateProperties.AGE_3, Math.min(3, state.getValue(BlockStateProperties.AGE_3) + 1)) : defaultBlockState();
        }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            final int age = state.getValue(BlockStateProperties.AGE_3);
            if (random.nextDouble() < TFCConfig.SERVER.plantGrowthChance.get() && age < 3) level.setBlock(pos, state.setValue(BlockStateProperties.AGE_3, age + 1), UPDATE_ALL);
        }
    }

    static class Creeping extends WildPlant
    {
        private static final Map<Direction, BooleanProperty> SIDES = Map.of(Direction.UP, BlockStateProperties.UP, Direction.DOWN, BlockStateProperties.DOWN,
            Direction.NORTH, BlockStateProperties.NORTH, Direction.SOUTH, BlockStateProperties.SOUTH,
            Direction.EAST, BlockStateProperties.EAST, Direction.WEST, BlockStateProperties.WEST);
        private final boolean stone;
        Creeping(Properties p) { this(p, false); }
        Creeping(Properties p, boolean stone)
        {
            super(p.replaceable(), null);
            this.stone = stone;
            BlockState state = defaultBlockState();
            for (BooleanProperty side : SIDES.values()) state = state.setValue(side, false);
            registerDefaultState(state);
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            builder.add(BlockStateProperties.UP, BlockStateProperties.DOWN, BlockStateProperties.NORTH, BlockStateProperties.SOUTH, BlockStateProperties.EAST, BlockStateProperties.WEST);
        }
        private boolean supported(LevelReader level, BlockPos pos, Direction side)
        {
            final BlockPos neighbor = pos.relative(side);
            final BlockState state = level.getBlockState(neighbor);
            return !state.is(NO_CREEP) && (!stone || state.is(CREEP_STONE)) && state.isFaceSturdy(level, neighbor, side.getOpposite());
        }
        BlockState connections(LevelReader level, BlockPos pos, BlockState state)
        {
            boolean any = false;
            for (Direction side : Direction.values())
            {
                final boolean supported = supported(level, pos, side);
                state = state.setValue(SIDES.get(side), supported);
                any |= supported;
            }
            return any ? state : Blocks.AIR.defaultBlockState();
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final BlockState result = connections(context.getLevel(), context.getClickedPos(), defaultBlockState());
            return result.isAir() ? null : result;
        }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            for (Direction side : Direction.values()) if (supported(level, pos, side)) return true;
            return false;
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            state = state.setValue(SIDES.get(side), supported(level, pos, side));
            for (BooleanProperty property : SIDES.values()) if (state.getValue(property)) return state;
            return Blocks.AIR.defaultBlockState();
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        {
            VoxelShape shape = Shapes.empty();
            if (state.getValue(BlockStateProperties.UP)) shape = Shapes.or(shape, box(0, 14, 0, 16, 16, 16));
            if (state.getValue(BlockStateProperties.DOWN)) shape = Shapes.or(shape, box(0, 0, 0, 16, 2, 16));
            if (state.getValue(BlockStateProperties.NORTH)) shape = Shapes.or(shape, box(0, 0, 0, 16, 16, 2));
            if (state.getValue(BlockStateProperties.SOUTH)) shape = Shapes.or(shape, box(0, 0, 14, 16, 16, 16));
            if (state.getValue(BlockStateProperties.WEST)) shape = Shapes.or(shape, box(0, 0, 0, 2, 16, 16));
            if (state.getValue(BlockStateProperties.EAST)) shape = Shapes.or(shape, box(14, 0, 0, 16, 16, 16));
            return shape;
        }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (!PlantRegrowth.canSpread(level, pos, random)) return;
            Direction side = Direction.getRandom(random);
            if (side == Direction.DOWN) side = Direction.UP;
            final BlockPos target = random.nextFloat() < 0.2f ? pos.relative(side).above() : pos.relative(side);
            if (level.isEmptyBlock(target))
            {
                final BlockState next = connections(level, target, defaultBlockState());
                if (!next.isAir()) level.setBlock(target, next, UPDATE_ALL);
            }
        }
        @Override protected BlockState rotate(BlockState state, Rotation rotation)
        {
            BlockState result = state;
            for (Direction side : Direction.Plane.HORIZONTAL) result = result.setValue(SIDES.get(rotation.rotate(side)), state.getValue(SIDES.get(side)));
            return result;
        }
        @Override protected BlockState mirror(BlockState state, Mirror mirror)
        {
            BlockState result = state;
            for (Direction side : Direction.Plane.HORIZONTAL) result = result.setValue(SIDES.get(mirror.mirror(side)), state.getValue(SIDES.get(side)));
            return result;
        }
    }

    static class Crop extends WildPlant
    {
        static final BooleanProperty MATURE = BooleanProperty.create("mature");
        private static final TagKey<Block> GROWS_ON = TagKey.create(Registries.BLOCK, LFC.id("wild_crop_grows_on"));

        Crop(Properties p)
        {
            super(p, null, true);
            registerDefaultState(defaultBlockState().setValue(MATURE, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(MATURE); }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final Level level = context.getLevel();
            final boolean mature = level instanceof ServerLevel server ? WildCropSeason.isMature(CalendarSystem.now(server), false, context.getClickedPos())
                : context.getPlayer() != null && CalendarSystem.clientDate(context.getPlayer())
                    .map(date -> WildCropSeason.isMature(date, true, context.getClickedPos())).orElse(false);
            return defaultBlockState().setValue(MATURE, mature);
        }

        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        { return level.getBlockState(pos.below()).is(GROWS_ON); }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        { return box(2, 0, 2, 14, 16, 14); }

        @Override
        protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            final boolean mature = WildCropSeason.isMature(CalendarSystem.now(level), false, pos);
            if (state.getValue(MATURE) != mature) level.setBlockAndUpdate(pos, state.setValue(MATURE, mature));
            if (state.hasProperty(TallCrop.PART))
            {
                final BlockPos other = state.getValue(TallCrop.PART) == WildCropSeason.Part.TOP ? pos.below() : pos.above();
                final BlockState partner = level.getBlockState(other);
                if (partner.is(this) && partner.getValue(MATURE) != mature)
                    level.setBlockAndUpdate(other, partner.setValue(MATURE, mature));
            }
        }
    }

    static final class SpreadingCrop extends Crop
    {
        private static final Map<Direction, BooleanProperty> SIDES = Map.of(
            Direction.NORTH, BlockStateProperties.NORTH, Direction.SOUTH, BlockStateProperties.SOUTH,
            Direction.EAST, BlockStateProperties.EAST, Direction.WEST, BlockStateProperties.WEST);
        private final String fruit;

        SpreadingCrop(Properties properties, String fruit)
        {
            super(properties);
            this.fruit = fruit;
            BlockState state = defaultBlockState();
            for (BooleanProperty property : SIDES.values()) state = state.setValue(property, false);
            registerDefaultState(state);
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            super.createBlockStateDefinition(builder);
            builder.add(BlockStateProperties.NORTH, BlockStateProperties.SOUTH, BlockStateProperties.EAST, BlockStateProperties.WEST);
        }

        BlockState connect(BlockState state, Direction direction)
        {
            return state.setValue(SIDES.get(direction), true);
        }

        Block fruit() { return LFC.block(fruit); }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            BlockState state = super.getStateForPlacement(context);
            for (Direction side : Direction.Plane.HORIZONTAL)
                state = state.setValue(SIDES.get(side), context.getLevel().getBlockState(context.getClickedPos().relative(side)).is(fruit()));
            return state;
        }

        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction side, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            state = super.updateShape(state, level, ticks, pos, side, neighborPos, neighbor, random);
            return !state.isAir() && side.getAxis().isHorizontal() ? state.setValue(SIDES.get(side), neighbor.is(fruit())) : state;
        }

        @Override protected BlockState rotate(BlockState state, Rotation rotation)
        {
            BlockState result = state;
            for (Direction side : Direction.Plane.HORIZONTAL) result = result.setValue(SIDES.get(rotation.rotate(side)), state.getValue(SIDES.get(side)));
            return result;
        }

        @Override protected BlockState mirror(BlockState state, Mirror mirror)
        {
            BlockState result = state;
            for (Direction side : Direction.Plane.HORIZONTAL) result = result.setValue(SIDES.get(mirror.mirror(side)), state.getValue(SIDES.get(side)));
            return result;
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

        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final BlockPos pos = context.getClickedPos();
            return pos.getY() < context.getLevel().getMaxY() && context.getLevel().getBlockState(pos.above()).canBeReplaced(context)
                ? super.getStateForPlacement(context) : null;
        }

        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack)
        {
            if (placer instanceof Player) level.setBlockAndUpdate(pos.above(), state.setValue(PART, WildCropSeason.Part.TOP));
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        { return box(2, 0, 2, 14, state.getValue(PART) == WildCropSeason.Part.TOP ? 8 : 16, 14); }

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

    static final class Twig extends WildPlant implements WoodWater
    {
        private static final VoxelShape SHAPE = box(2, 0, 2, 14, 2, 14);

        Twig(Properties p)
        {
            super(p, null);
            registerDefaultState(defaultBlockState().setValue(WoodWater.FLUID, WoodWater.Content.EMPTY));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            builder.add(WoodWater.FLUID);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            return defaultBlockState().setValue(WoodWater.FLUID, WoodWater.of(context.getLevel().getFluidState(context.getClickedPos())));
        }

        @Override
        protected FluidState getFluidState(BlockState state)
        {
            return WoodWater.fluid(state);
        }

        @Override
        protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            final FluidState fluid = WoodWater.fluid(state);
            if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            return direction == Direction.DOWN && !state.canSurvive(level, pos)
                ? state.getFluidState().createLegacyBlock() : state;
        }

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
            if (level instanceof ServerLevel server && server.mayInteract(player, pos) && server.setBlock(pos, state.getFluidState().createLegacyBlock(), UPDATE_ALL) && !player.isCreative())
            {
                for (ItemStack drop : getDrops(state, server, pos, null, player, ItemStack.EMPTY))
                    player.getInventory().placeItemBackInInventory(drop, Prediction.SERVER_ONLY);
            }
            return InteractionResult.SUCCESS;
        }
    }
}
