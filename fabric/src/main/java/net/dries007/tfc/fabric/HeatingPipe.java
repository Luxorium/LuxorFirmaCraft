/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** TFC steel pipe: connections form pump paths; it does not itself store fluid. */
final class HeatingPipe extends Block implements LiquidBlockContainer, BucketPickup
{
    enum Content implements StringRepresentable
    {
        EMPTY, WATER, SALT_WATER, SPRING_WATER;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
        static Fluid spring() { return BuiltInRegistries.FLUID.getOptional(LFC.id("spring_water")).orElse(Fluids.EMPTY); }
        static Content of(FluidState state)
        {
            if (state.isEmpty()) return EMPTY;
            if (!state.isSource()) return null;
            Fluid f = state.getType();
            if (f == Fluids.WATER) return WATER;
            if (f == RiverWater.SALT) return SALT_WATER;
            if (f == spring()) return SPRING_WATER;
            return null;
        }
        FluidState state()
        {
            return switch (this) {
                case EMPTY -> Fluids.EMPTY.defaultFluidState();
                case WATER -> Fluids.WATER.getSource();
                case SALT_WATER -> ((FlowingFluid) RiverWater.SALT).getSource();
                case SPRING_WATER -> spring() instanceof FlowingFluid f ? f.getSource() : Fluids.EMPTY.defaultFluidState();
            };
        }
    }
    static final EnumProperty<Content> FLUID = EnumProperty.create("fluid", Content.class);
    HeatingPipe(Properties p)
    {
        super(p.strength(5f).sound(BlockSoundSets.METAL).noOcclusion());
        BlockState state = defaultBlockState().setValue(FLUID, Content.EMPTY);
        for (Direction dir : Direction.values()) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(dir), false);
        registerDefaultState(state);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    { builder.add(FLUID); for (Direction d : Direction.values()) builder.add(PipeBlock.PROPERTY_BY_DIRECTION.get(d)); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        Content content = Content.of(context.getLevel().getFluidState(context.getClickedPos()));
        if (content == null) content = Content.EMPTY;
        return connect(context.getLevel(), context.getClickedPos(), defaultBlockState().setValue(FLUID, content), context.getNearestLookingDirection());
    }
    private BlockState connect(LevelReader level, BlockPos pos, BlockState state, Direction fallback)
    {
        for (Direction dir : Direction.values()) if (!level.hasChunkAt(pos.relative(dir))) return state;
        int connections = 0; Direction last = null;
        for (Direction dir : Direction.values())
        {
            BooleanProperty property = PipeBlock.PROPERTY_BY_DIRECTION.get(dir);
            if (fallback == null && state.getValue(property)) fallback = dir;
            BlockPos next = pos.relative(dir);
            Block block = level.getBlockState(next).getBlock();
            boolean connected = block == this || (dir == Direction.UP && BuiltInRegistries.BLOCK.getKey(block).equals(LFC.id("steel_pump")));
            state = state.setValue(property, connected);
            if (connected) { connections++; last = dir; }
        }
        if (connections == 0)
        {
            if (fallback == null) fallback = Direction.UP;
            state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(fallback), true).setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(fallback.getOpposite()), true);
        }
        else if (connections == 1) state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(last.getOpposite()), true);
        return state;
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        return connect(level, pos, state, null);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        VoxelShape shape = box(5, 5, 5, 11, 11, 11);
        for (Direction d : Direction.values()) if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d)))
            shape = Shapes.or(shape, switch (d) {
                case DOWN -> box(5,0,5,11,5,11); case UP -> box(5,11,5,11,16,11);
                case NORTH -> box(5,5,0,11,11,5); case SOUTH -> box(5,5,11,11,11,16);
                case WEST -> box(0,5,5,5,11,11); case EAST -> box(11,5,5,16,11,11);
            });
        return shape;
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation)
    {
        BlockState result = state;
        for (Direction d : Direction.values()) result = result.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(rotation.rotate(d)), state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d)));
        return result;
    }
    @Override protected BlockState mirror(BlockState state, Mirror mirror)
    {
        BlockState result = state;
        for (Direction d : Direction.values()) result = result.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(mirror.mirror(d)), state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d)));
        return result;
    }
    @Override protected FluidState getFluidState(BlockState state) { return state.getValue(FLUID).state(); }
    @Override public boolean canPlaceLiquid(LivingEntity e, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    { Content value = Content.of(fluid); return state.getValue(FLUID) == Content.EMPTY && value != null && value != Content.EMPTY; }
    @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
    {
        if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
        if (!level.isClientSide())
        {
            if (!level.setBlock(pos, state.setValue(FLUID, Content.of(fluid)), UPDATE_ALL)) return false;
            level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        }
        return true;
    }
    @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    {
        Content value = state.getValue(FLUID);
        if (value == Content.EMPTY || !level.setBlock(pos, state.setValue(FLUID, Content.EMPTY), UPDATE_ALL)) return ItemStack.EMPTY;
        return new ItemStack(value == Content.SALT_WATER ? LFC.item("bucket/salt_water") : value == Content.SPRING_WATER ? LFC.item("bucket/spring_water") : Items.WATER_BUCKET);
    }
    @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
}
