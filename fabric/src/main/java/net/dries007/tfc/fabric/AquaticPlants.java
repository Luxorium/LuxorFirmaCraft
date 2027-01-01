/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PlaceOnFluidBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class AquaticPlants
{
    private static final TagKey<Block> GRAVEL = TagKey.create(Registries.BLOCK, net.minecraft.resources.Identifier.parse("c:gravels"));
    private static final TagKey<Block> SAND = TagKey.create(Registries.BLOCK, net.minecraft.resources.Identifier.parse("c:sands"));
    static final TagKey<net.minecraft.world.level.material.Fluid> FRESH_WATER = TagKey.create(Registries.FLUID, LFC.id("fresh_water"));
    private static final TagKey<net.minecraft.world.level.material.Fluid> SALT_WATER = TagKey.create(Registries.FLUID, LFC.id("salt_water"));
    private static final IntegerProperty AGE = BlockStateProperties.AGE_3;

    static void register()
    {
        CoralPlants.register();
        AquaticAdditional.register();
        for (String name : List.of("arrowhead", "bur_reed", "cattail", "marigold", "pickerelweed", "phragmite", "water_taro"))
            LFC.block("plant/" + name, Tall::new);
        for (String name : List.of("lotus", "duckweed", "green_algae", "white_water_lily", "purple_water_lily", "yellow_water_lily", "sargassum", "pistia", "red_algae"))
        {
            final String path = "plant/" + name;
            final Block block = LFC.blockOnly(path, (name.equals("sargassum") || name.equals("red_algae")) ? SaltFloating::new : Floating::new);
            LFC.item(path, p -> new PlaceOnFluidBlockItem(block, p.useBlockDescriptionPrefix()));
        }
        for (String name : List.of("sago", "milfoil"))
            LFC.block("plant/" + name, p -> new Submerged(Vegetation.xz(p)));
        for (String name : List.of("anemone_green", "anemone_purple"))
            LFC.block("plant/" + name, p -> new AquaticReef(p,true));
        for (String name : List.of("anemone_large_orange", "anemone_large_purple", "starfish"))
            LFC.block("plant/" + name, AquaticAnemone::new);
        for (String name : List.of("mussels", "barnacles"))
            LFC.block("plant/" + name, AquaticReef::new);
    }

    private static boolean substrate(BlockState state)
    {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(GRAVEL) || state.is(SAND) || state.is(Blocks.GRAVEL);
    }

    private static Properties properties(Properties properties)
    {
        return properties.noCollision().noOcclusion().replaceable().strength(0).sound(BlockSoundSets.GRASS)
            .pushReaction(PushReaction.POPPED).randomTicks();
    }

    private enum Part implements StringRepresentable
    {
        UPPER, LOWER;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }
    private static final EnumProperty<GroundFluidBlock.Content> FLUID = EnumProperty.create("fluid", GroundFluidBlock.Content.class,
        content -> content == GroundFluidBlock.Content.EMPTY || content.fresh());
    private static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    private static class Floating extends Block
    {
        private static final VoxelShape SHAPE = box(1, 1, 1, 15, 1.5, 15);
        Floating(Properties p)
        {
            super(AquaticPlants.properties(p));
            registerDefaultState(defaultBlockState().setValue(AGE, 0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(AGE); }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            return level.getFluidState(pos.below()).is(FRESH_WATER);
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            return direction == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
        }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (random.nextDouble() < TFCConfig.SERVER.plantGrowthChance.get() && state.getValue(AGE) < 3)
                level.setBlock(pos, state.setValue(AGE, state.getValue(AGE) + 1), UPDATE_CLIENTS);
            PlantRegrowth.spreadFloating(state, level, pos, random);
        }
    }

    private static final class SaltFloating extends Floating
    {
        SaltFloating(Properties properties) { super(properties); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            return level.getFluidState(pos.below()).is(SALT_WATER);
        }
    }

    private static class Submerged extends Block implements LiquidBlockContainer, BucketPickup
    {
        private static final VoxelShape SHAPE = box(2, 0, 2, 14, 16, 14);
        Submerged(Properties p)
        {
            super(AquaticPlants.properties(p));
            registerDefaultState(defaultBlockState().setValue(FLUID, GroundFluidBlock.Content.EMPTY));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FLUID); }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
            final GroundFluidBlock.Content content = GroundFluidBlock.Content.of(fluid);
            return content != null && content.fresh() ? defaultBlockState().setValue(FLUID, content) : null;
        }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            return state.getValue(FLUID).fresh() && substrate(level.getBlockState(pos.below()));
        }
        @Override protected FluidState getFluidState(BlockState state)
        {
            return state.getValue(FLUID).state();
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            final FluidState fluid = state.getFluidState();
            if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            return direction == Direction.DOWN && !state.canSurvive(level, pos) ? state.getFluidState().createLegacyBlock() : state;
        }
        @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
        {
            final GroundFluidBlock.Content content = GroundFluidBlock.Content.of(fluid);
            return state.getValue(FLUID) == GroundFluidBlock.Content.EMPTY && content != null && content.fresh();
        }
        @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
        {
            if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
            if (!level.isClientSide())
            {
                level.setBlock(pos, state.setValue(FLUID, GroundFluidBlock.Content.of(fluid)), UPDATE_ALL);
                level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            }
            return true;
        }
        @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
        {
            final GroundFluidBlock.Content content = state.getValue(FLUID);
            if (content == GroundFluidBlock.Content.EMPTY) return ItemStack.EMPTY;
            level.setBlock(pos, state.setValue(FLUID, GroundFluidBlock.Content.EMPTY), UPDATE_ALL);
            return content.bucket();
        }
        @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
    }

    private static final class Tall extends Submerged
    {
        private static final VoxelShape UPPER_SHAPE = box(2, 0, 2, 14, 8, 14);
        Tall(Properties p)
        {
            super(p);
            registerDefaultState(defaultBlockState().setValue(PART, Part.LOWER).setValue(AGE, 0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        {
            super.createBlockStateDefinition(builder);
            builder.add(PART, AGE);
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        {
            return state.getValue(PART) == Part.UPPER ? UPPER_SHAPE : super.getShape(state, level, pos, context);
        }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            if (state.getValue(PART) == Part.LOWER) return super.canSurvive(state, level, pos);
            final BlockState below = level.getBlockState(pos.below());
            return below.is(this) && below.getValue(PART) == Part.LOWER;
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final BlockPos pos = context.getClickedPos();
            if (pos.getY() >= context.getLevel().getMaxY()) return null;
            final FluidState above = context.getLevel().getFluidState(pos.above());
            final GroundFluidBlock.Content upper = GroundFluidBlock.Content.of(above);
            if (upper == null || (upper != GroundFluidBlock.Content.EMPTY && !upper.fresh())
                || !context.getLevel().getBlockState(pos.above()).canBeReplaced(context)) return null;
            return super.getStateForPlacement(context);
        }
        @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack)
        {
            final GroundFluidBlock.Content fluid = GroundFluidBlock.Content.of(level.getFluidState(pos.above()));
            if (fluid == null || (fluid != GroundFluidBlock.Content.EMPTY && !fluid.fresh()))
            {
                level.setBlock(pos, state.getFluidState().createLegacyBlock(), UPDATE_ALL);
                return;
            }
            level.setBlock(pos.above(), defaultBlockState().setValue(PART, Part.UPPER).setValue(FLUID, fluid), UPDATE_ALL);
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            final Part part = state.getValue(PART);
            if (direction == (part == Part.LOWER ? Direction.UP : Direction.DOWN)
                && (!neighbor.is(this) || neighbor.getValue(PART) == part)) return state.getFluidState().createLegacyBlock();
            return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
        }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (random.nextDouble() < TFCConfig.SERVER.plantGrowthChance.get() && state.getValue(AGE) < 3)
                level.setBlock(pos, state.setValue(AGE, state.getValue(AGE) + 1), UPDATE_CLIENTS);
            if (!PlantRegrowth.canSpread(level, pos, random) || state.getValue(PART) != Part.LOWER) return;
            final BlockPos target = PlantRegrowth.spreadSubmerged(state, level, pos, random, FLUID);
            if (target == null) return;
            final BlockState upperState = level.getBlockState(target.above());
            final var upperFluid = upperState.getFluidState();
            final var upper = GroundFluidBlock.Content.of(upperFluid);
            if (upper == null || (upper != GroundFluidBlock.Content.EMPTY && !upper.fresh())
                || (!upperState.isAir() && (upperFluid.isEmpty() || upperState.getBlock() != upperFluid.getType().defaultFluidState().createLegacyBlock().getBlock()))) return;
            final var lower = GroundFluidBlock.Content.of(level.getFluidState(target));
            level.setBlock(target, defaultBlockState().setValue(PART, Part.LOWER).setValue(FLUID, lower), UPDATE_CLIENTS);
            level.setBlock(target.above(), defaultBlockState().setValue(PART, Part.UPPER).setValue(FLUID, upper), UPDATE_CLIENTS);
        }
        @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player)
        {
            if (!level.isClientSide())
            {
                final BlockPos lowerPos = state.getValue(PART) == Part.UPPER ? pos.below() : pos;
                final BlockState lower = level.getBlockState(lowerPos);
                if (lower.is(this) && lower.getValue(PART) == Part.LOWER)
                {
                    if (!player.isCreative()) Block.dropResources(lower, level, lowerPos, null, player, player.getMainHandItem());
                    if (!lowerPos.equals(pos))
                    {
                        level.setBlock(lowerPos, lower.getFluidState().createLegacyBlock(), UPDATE_ALL | UPDATE_SUPPRESS_DROPS | UPDATE_KNOWN_SHAPE);
                        level.levelEvent(null, net.minecraft.world.level.block.LevelEvent.PARTICLES_DESTROY_BLOCK, lowerPos, Block.getId(lower));
                    }
                }
            }
            return super.playerWillDestroy(level, pos, state, player);
        }
        @Override public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, BlockEntity entity, ItemStack stack)
        {
            super.playerDestroy(level, player, pos, Blocks.AIR.defaultBlockState(), entity, stack);
        }
    }
}
