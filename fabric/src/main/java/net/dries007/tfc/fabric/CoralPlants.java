/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.StandingAndWallBlockItem;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Saltwater coral plants, floor fans and wall fans, including living-to-dead transitions. */
final class CoralPlants
{
    static final EnumProperty<GroundFluidBlock.Content> FLUID = EnumProperty.create("fluid", GroundFluidBlock.Content.class,
        c -> c == GroundFluidBlock.Content.EMPTY || c == GroundFluidBlock.Content.SALT_WATER);
    private static final TagKey<net.minecraft.world.level.material.Fluid> WATER = TagKey.create(Registries.FLUID, LFC.id("any_infinite_water"));

    static void register()
    {
        LFC.block("sea_pickle", p -> new SeaPickle(p.lightLevel(state -> state.getValue(FLUID) == GroundFluidBlock.Content.EMPTY
            ? 0 : 3 + 3 * state.getValue(BlockStateProperties.PICKLES))));
        for (String species : new String[]{"tube", "brain", "bubble", "fire", "horn"})
        {
            for (boolean living : new boolean[]{false, true})
            {
                final String base = "coral/" + species + (living ? "_coral" : "_dead_coral");
                LFC.block(base, p -> new Plant(p, species, living, false));
                final Block floor = LFC.blockOnly(base + "_fan", p -> new Plant(p, species, living, true));
                final Block wall = LFC.blockOnly(base + "_wall_fan", p -> new Wall(p, species, living));
                LFC.item(base + "_fan", p -> new StandingAndWallBlockItem(floor, wall, Direction.DOWN, p.useBlockDescriptionPrefix()));
            }
        }
    }

    static final class SeaPickle extends Block implements LiquidBlockContainer, BucketPickup
    {
        SeaPickle(Properties properties)
        {
            super(properties.mapColor(MapColor.COLOR_GREEN).noOcclusion().sound(BlockSoundSets.SLIME_BLOCK)
                .pushReaction(net.minecraft.world.level.material.PushReaction.POPPED));
            registerDefaultState(defaultBlockState().setValue(FLUID, GroundFluidBlock.Content.EMPTY).setValue(BlockStateProperties.PICKLES, 1));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        { builder.add(FLUID, BlockStateProperties.PICKLES); }
        @Override protected FluidState getFluidState(BlockState state) { return state.getValue(FLUID).state(); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final BlockState existing = context.getLevel().getBlockState(context.getClickedPos());
            if (existing.is(this)) return existing.setValue(BlockStateProperties.PICKLES, Math.min(4, existing.getValue(BlockStateProperties.PICKLES) + 1));
            return defaultBlockState().setValue(FLUID, existing.getFluidState().getType() == RiverWater.SALT ? GroundFluidBlock.Content.SALT_WATER : GroundFluidBlock.Content.EMPTY);
        }
        @Override protected boolean canBeReplaced(BlockState state, BlockPlaceContext context)
        { return context.getItemInHand().is(asItem()) && state.getValue(BlockStateProperties.PICKLES) < 4 || super.canBeReplaced(state, context); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            final BlockPos below = pos.below(); final BlockState support = level.getBlockState(below);
            return !support.getCollisionShape(level, below).getFaceShape(Direction.UP).isEmpty() || support.isFaceSturdy(level, below, Direction.UP);
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        {
            return switch (state.getValue(BlockStateProperties.PICKLES)) {
                case 2 -> box(3,0,3,13,6,13);
                case 3 -> box(2,0,2,14,6,14);
                case 4 -> box(2,0,2,14,7,14);
                default -> box(6,0,6,10,6,10);
            };
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            final FluidState fluid = state.getFluidState();
            if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            return state.canSurvive(level, pos) ? state : Blocks.AIR.defaultBlockState();
        }
        @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
        { return state.getValue(FLUID) == GroundFluidBlock.Content.EMPTY && fluid.isSource() && fluid.getType() == RiverWater.SALT; }
        @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
        {
            if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
            if (!level.isClientSide()) { level.setBlock(pos, state.setValue(FLUID, GroundFluidBlock.Content.SALT_WATER), UPDATE_ALL); level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level)); }
            return true;
        }
        @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
        {
            if (state.getValue(FLUID) == GroundFluidBlock.Content.EMPTY) return ItemStack.EMPTY;
            if (!level.setBlock(pos, state.setValue(FLUID, GroundFluidBlock.Content.EMPTY), UPDATE_ALL)) return ItemStack.EMPTY;
            return new ItemStack(LFC.item("bucket/salt_water"));
        }
        @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
    }

    private static MapColor color(String species)
    {
        return switch (species) {
            case "tube" -> MapColor.COLOR_BLUE;
            case "brain" -> MapColor.COLOR_PINK;
            case "bubble" -> MapColor.COLOR_PURPLE;
            case "fire" -> MapColor.COLOR_RED;
            default -> MapColor.COLOR_YELLOW;
        };
    }

    static class Plant extends Block implements LiquidBlockContainer, BucketPickup
    {
        final String species;
        final boolean living, fan;
        Plant(Properties properties, String species, boolean living, boolean fan)
        {
            super(configure(properties, species, living));
            this.species = species; this.living = living; this.fan = fan;
            registerDefaultState(defaultBlockState().setValue(FLUID, GroundFluidBlock.Content.EMPTY));
        }
        private static Properties configure(Properties properties, String species, boolean living)
        {
            properties.mapColor(living ? color(species) : MapColor.COLOR_GRAY).noCollision().instabreak();
            return living ? properties.sound(BlockSoundSets.WET_GRASS) : properties.requiresCorrectToolForDrops();
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FLUID); }
        @Override protected FluidState getFluidState(BlockState state) { return state.getValue(FLUID).state(); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            final FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
            return defaultBlockState().setValue(FLUID, fluid.getType() == RiverWater.SALT ? GroundFluidBlock.Content.SALT_WATER : GroundFluidBlock.Content.EMPTY);
        }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            final BlockPos below = pos.below();
            return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        { return fan ? box(2, 0, 2, 14, 4, 14) : box(2, 0, 2, 14, 15, 14); }
        private boolean wet(BlockState state, BlockGetter level, BlockPos pos)
        {
            if (state.getFluidState().is(WATER)) return true;
            for (Direction direction : Direction.values()) if (level.getFluidState(pos.relative(direction)).is(WATER)) return true;
            return false;
        }
        private void scheduleIfDry(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, RandomSource random)
        { if (living && !wet(state, level, pos)) ticks.scheduleTick(pos, this, 60 + random.nextInt(40)); }
        @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved)
        {
            if (living && !level.isClientSide() && !wet(state, level, pos)) level.scheduleTick(pos, this, 60 + level.getRandom().nextInt(40));
        }
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (living && !wet(state, level, pos))
            {
                final String suffix = this instanceof Wall ? "_wall_fan" : fan ? "_fan" : "";
                BlockState dead = LFC.block("coral/" + species + "_dead_coral" + suffix).defaultBlockState().setValue(FLUID, GroundFluidBlock.Content.EMPTY);
                if (this instanceof Wall) dead = dead.setValue(BlockStateProperties.HORIZONTAL_FACING, state.getValue(BlockStateProperties.HORIZONTAL_FACING));
                level.setBlock(pos, dead, UPDATE_CLIENTS);
            }
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            if (direction == Direction.DOWN && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
            scheduleIfDry(state, level, ticks, pos, random);
            final FluidState fluid = state.getFluidState();
            if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            return state;
        }
        @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
        { return state.getValue(FLUID) == GroundFluidBlock.Content.EMPTY && fluid.isSource() && fluid.getType() == RiverWater.SALT; }
        @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
        {
            if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
            if (!level.isClientSide()) { level.setBlock(pos, state.setValue(FLUID, GroundFluidBlock.Content.SALT_WATER), UPDATE_ALL); level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level)); }
            return true;
        }
        @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
        {
            if (state.getValue(FLUID) == GroundFluidBlock.Content.EMPTY) return ItemStack.EMPTY;
            if (!level.setBlock(pos, state.setValue(FLUID, GroundFluidBlock.Content.EMPTY), UPDATE_ALL)) return ItemStack.EMPTY;
            return new ItemStack(LFC.item("bucket/salt_water"));
        }
        @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
    }

    static final class Wall extends Plant
    {
        Wall(Properties properties, String species, boolean living)
        {
            super(properties, species, living, true);
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
        { super.createBlockStateDefinition(builder); builder.add(BlockStateProperties.HORIZONTAL_FACING); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext context)
        {
            BlockState state = super.getStateForPlacement(context);
            for (Direction direction : context.getNearestLookingDirections())
                if (direction.getAxis().isHorizontal())
                {
                    final BlockState candidate = state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction.getOpposite());
                    if (candidate.canSurvive(context.getLevel(), context.getClickedPos())) return candidate;
                }
            return null;
        }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            final Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            final BlockPos support = pos.relative(facing.getOpposite());
            return level.getBlockState(support).isFaceSturdy(level, support, facing);
        }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            if (direction.getOpposite() == state.getValue(BlockStateProperties.HORIZONTAL_FACING) && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
            if (living && !wetForWall(state, level, pos)) ticks.scheduleTick(pos, this, 60 + random.nextInt(40));
            final FluidState fluid = state.getFluidState();
            if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            return state;
        }
        private boolean wetForWall(BlockState state, BlockGetter level, BlockPos pos)
        {
            if (state.getFluidState().is(WATER)) return true;
            for (Direction d : Direction.values()) if (level.getFluidState(pos.relative(d)).is(WATER)) return true;
            return false;
        }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
        {
            return switch (state.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
                case NORTH -> box(0,4,5,16,12,16);
                case SOUTH -> box(0,4,0,16,12,11);
                case WEST -> box(5,4,0,16,12,16);
                default -> box(0,4,0,11,12,16);
            };
        }
        @Override protected BlockState rotate(BlockState state, Rotation rotation)
        { return state.setValue(BlockStateProperties.HORIZONTAL_FACING, rotation.rotate(state.getValue(BlockStateProperties.HORIZONTAL_FACING))); }
        @Override protected BlockState mirror(BlockState state, Mirror mirror)
        { return rotate(state, mirror.getRotation(state.getValue(BlockStateProperties.HORIZONTAL_FACING))); }
    }
}
