/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.Mirror;
import net.dries007.tfc.common.blocks.DirectionPropertyBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class AquaticReef extends Block implements LiquidBlockContainer, BucketPickup
{
    private static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    private static final EnumProperty<GroundFluidBlock.Content> FLUID = EnumProperty.create("fluid", GroundFluidBlock.Content.class,
        c -> c == GroundFluidBlock.Content.EMPTY || c == GroundFluidBlock.Content.SALT_WATER || c == GroundFluidBlock.Content.FLOWING_SALT_WATER);
    private static final List<TagKey<Block>> SUPPORT = List.of("stones", "stones/smooth", "cobblestones", "sandstone/blocks").stream()
        .map(path -> TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", path))).toList();

    private final boolean anemone;
    AquaticReef(Properties properties) { this(properties,false); }
    AquaticReef(Properties properties,boolean anemone)
    {
        super(properties.noCollision().noOcclusion().replaceable().strength(0).sound(BlockSoundSets.BASALT).pushReaction(PushReaction.POPPED).randomTicks());
        this.anemone=anemone;
        BlockState state = defaultBlockState().setValue(OPEN, false).setValue(FLUID, GroundFluidBlock.Content.EMPTY);
        for (Direction direction : Direction.values()) state = state.setValue(DirectionPropertyBlock.getProperty(direction), false);
        registerDefaultState(state);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(OPEN, FLUID);
        for (Direction direction : Direction.values()) builder.add(DirectionPropertyBlock.getProperty(direction));
    }

    private boolean supports(LevelReader level, BlockPos pos, Direction direction)
    {
        final BlockPos target = pos.relative(direction);
        final BlockState state = level.getBlockState(target);
        return (anemone ? state.is(AquaticAnemone.SUPPORT) : SUPPORT.stream().anyMatch(state::is)) && state.isFaceSturdy(level, target, direction.getOpposite());
    }

    static boolean hasFace(BlockState state)
    {
        for (Direction direction : Direction.values()) if (state.getValue(DirectionPropertyBlock.getProperty(direction))) return true;
        return false;
    }

    BlockState withFaces(LevelReader level,BlockPos pos,BlockState state)
    {
        for(Direction direction:Direction.values())state=state.setValue(DirectionPropertyBlock.getProperty(direction),supports(level,pos,direction));
        return state;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        final BlockPos pos = context.getClickedPos();
        GroundFluidBlock.Content content = GroundFluidBlock.Content.of(context.getLevel().getFluidState(pos));
        if (content == null || content.fresh()) content = GroundFluidBlock.Content.EMPTY;
        BlockState state = defaultBlockState().setValue(FLUID, content).setValue(OPEN, content == GroundFluidBlock.Content.SALT_WATER);
        for (Direction direction : Direction.values()) state = state.setValue(DirectionPropertyBlock.getProperty(direction), supports(context.getLevel(), pos, direction));
        return hasFace(state) ? state : null;
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        for (Direction direction : Direction.values()) if (supports(level, pos, direction)) return true;
        return false;
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        final FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        state = state.setValue(DirectionPropertyBlock.getProperty(direction), supports(level, pos, direction));
        return hasFace(state) ? state : fluid.createLegacyBlock();
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        VoxelShape shape = Shapes.empty();
        for (Direction direction : Direction.values()) if (state.getValue(DirectionPropertyBlock.getProperty(direction)))
        {
            final VoxelShape face = switch (direction)
            {
                case DOWN -> box(0, 0, 0, 16, 2, 16);
                case UP -> box(0, 14, 0, 16, 16, 16);
                case NORTH -> box(0, 0, 0, 16, 16, 2);
                case SOUTH -> box(0, 0, 14, 16, 16, 16);
                case WEST -> box(0, 0, 0, 2, 16, 16);
                case EAST -> box(14, 0, 0, 16, 16, 16);
            };
            shape = Shapes.or(shape, face);
        }
        return shape;
    }

    @Override protected FluidState getFluidState(BlockState state) { return state.getValue(FLUID).state(); }
    @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    {
        final GroundFluidBlock.Content content = GroundFluidBlock.Content.of(fluid);
        return state.getValue(FLUID) == GroundFluidBlock.Content.EMPTY
            && (content == GroundFluidBlock.Content.SALT_WATER || content == GroundFluidBlock.Content.FLOWING_SALT_WATER);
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

    @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
    {
        if(!PlantRegrowth.canSpread(level,pos,random)) return;
        Direction direction=Direction.getRandom(random);if(direction==Direction.DOWN)direction=Direction.UP;
        BlockPos target=random.nextFloat()<.2f?pos.relative(direction).above():pos.relative(direction);
        BlockState current=level.getBlockState(target);if(!current.isAir() && !KelpColumns.emptyFluid(current))return;
        var content=GroundFluidBlock.Content.of(current.getFluidState());
        if(content!=GroundFluidBlock.Content.EMPTY && content!=GroundFluidBlock.Content.SALT_WATER && content!=GroundFluidBlock.Content.FLOWING_SALT_WATER)return;
        BlockState next=state.setValue(FLUID,content);
        for(Direction side:Direction.values())next=next.setValue(DirectionPropertyBlock.getProperty(side),supports(level,target,side));
        if(hasFace(next))level.setBlockAndUpdate(target,next);
    }

    @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean flag)
    {
        if (!level.isClientSide() && state.getValue(OPEN))
        {
            level.setBlock(pos, state.setValue(OPEN, false), UPDATE_ALL);
            level.scheduleTick(pos, this, level.getRandom().nextInt(120) + 40);
        }
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (state.getValue(FLUID) != GroundFluidBlock.Content.SALT_WATER) return;
        if (level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) level.setBlock(pos, state.setValue(OPEN, true), UPDATE_ALL);
        else level.scheduleTick(pos, this, 160);
    }

    private static BlockState transform(BlockState state, UnaryOperator<Direction> transform)
    {
        BlockState result = state;
        for (Direction direction : Direction.values())
            result = result.setValue(DirectionPropertyBlock.getProperty(transform.apply(direction)), state.getValue(DirectionPropertyBlock.getProperty(direction)));
        return result;
    }
    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return transform(state, rotation::rotate); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return transform(state, mirror::mirror); }
}
