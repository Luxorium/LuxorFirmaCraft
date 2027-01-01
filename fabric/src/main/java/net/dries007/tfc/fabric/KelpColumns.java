/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.Optional;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Source TFC saltwater kelp columns and their feature. */
final class KelpColumns
{
    static final EnumProperty<GroundFluidBlock.Content> FLUID = EnumProperty.create("fluid", GroundFluidBlock.Content.class,
        value -> value == GroundFluidBlock.Content.EMPTY || value == GroundFluidBlock.Content.SALT_WATER);

    static void register()
    {
        for (String name : new String[]{"leafy_kelp", "winged_kelp"})
        {
            LFC.blockOnly("plant/" + name + "_plant", p -> new Body(p, name));
            LFC.block("plant/" + name, p -> new Head(p, name));
        }
    }

    static boolean place(WorldGenLevel level, BlockPos origin, RandomSource random, JsonObject config)
    {
        final String bodyName = config.get("body").getAsString();
        final String headName = config.get("head").getAsString();
        final BlockState body = LFC.block(bodyName.substring(4)).defaultBlockState().setValue(FLUID, GroundFluidBlock.Content.SALT_WATER);
        final BlockState head = LFC.block(headName.substring(4)).defaultBlockState().setValue(FLUID, GroundFluidBlock.Content.SALT_WATER);
        final int tries = config.get("tries").getAsInt(), radius = config.get("radius").getAsInt();
        final int min = config.get("min_height").getAsInt(), max = config.get("max_height").getAsInt();
        boolean placed = false;
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < tries; i++)
        {
            final int x = origin.getX() + random.nextInt(radius) - random.nextInt(radius);
            final int z = origin.getZ() + random.nextInt(radius) - random.nextInt(radius);
            pos.set(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z), z);
            final BlockState existing = level.getBlockState(pos);
            if (existing.getFluidState().getType() != RiverWater.SALT || !emptyFluid(existing) || !existing.canSurvive(level, pos)) continue;
            final int height = random.nextIntBetweenInclusive(min, max);
            for (int y = 1; y <= height; y++)
            {
                final BlockState old = level.getBlockState(pos);
                if (body.canSurvive(level, pos) && emptyFluid(old))
                {
                    if (y == height || !emptyFluid(level.getBlockState(pos.above())))
                    {
                        if (!level.getBlockState(pos.below()).is(head.getBlock()))
                            level.setBlock(pos, head.setValue(BlockStateProperties.AGE_25, random.nextIntBetweenInclusive(22, 25)), 16);
                        break;
                    }
                    level.setBlock(pos, body, 16);
                }
                pos.move(Direction.UP);
            }
            placed = true;
        }
        return placed;
    }

    static boolean emptyFluid(BlockState state)
    {
        final FluidState fluid = state.getFluidState();
        return !fluid.isEmpty() && state.getBlock() == fluid.getType().defaultFluidState().createLegacyBlock().getBlock();
    }

    private abstract static class Part extends Block implements LiquidBlockContainer, BucketPickup
    {
        final String name;
        Part(Properties p, String name)
        {
            super(p.mapColor(MapColor.PLANT).noCollision().noOcclusion().strength(0).sound(BlockSoundSets.WEEPING_VINES)
                .pushReaction(PushReaction.POPPED).dynamicShape().offsetType(net.minecraft.world.level.block.state.BlockBehaviour.OffsetType.XZ).randomTicks());
            this.name = name;
        }
        Block body() { return LFC.block("plant/" + name + "_plant"); }
        Block head() { return LFC.block("plant/" + name); }
        @Override protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean data) { return new ItemStack(head()); }
        @Override protected FluidState getFluidState(BlockState state) { return state.getValue(FLUID).state(); }
        @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid) { return false; }
        @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) { return false; }
        @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state) { return ItemStack.EMPTY; }
        @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            final BlockPos below = pos.below();
            final BlockState support = level.getBlockState(below);
            return support.is(body()) || support.is(head()) || support.is(BlockTags.LEAVES)
                || support.isFaceSturdy(level, below, Direction.UP);
        }
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        { if (!state.canSurvive(level, pos)) level.destroyBlock(pos, true); }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
        {
            if (direction == Direction.DOWN && !state.canSurvive(level, pos)) ticks.scheduleTick(pos, this, 1);
            final FluidState fluid = state.getFluidState();
            if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            if (direction == Direction.UP)
            {
                final boolean connected = neighbor.is(body()) || neighbor.is(head());
                if (this instanceof Head && connected) return body().defaultBlockState().setValue(FLUID, state.getValue(FLUID));
                if (this instanceof Body && !connected)
                    return head().defaultBlockState().setValue(FLUID, state.getValue(FLUID)).setValue(BlockStateProperties.AGE_25, random.nextInt(25));
            }
            return state;
        }
    }

    private static final class Body extends Part
    {
        Body(Properties p, String name) { super(p, name); registerDefaultState(defaultBlockState().setValue(FLUID, GroundFluidBlock.Content.EMPTY)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FLUID); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return box(5, 0, 5, 11, 16, 11).move(s.getOffset(p)); }
    }

    private static final class Head extends Part
    {
        Head(Properties p, String name) { super(p, name); registerDefaultState(defaultBlockState().setValue(FLUID, GroundFluidBlock.Content.EMPTY).setValue(BlockStateProperties.AGE_25, 0)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FLUID, BlockStateProperties.AGE_25); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return box(5, 0, 5, 11, 12, 11).move(s.getOffset(p)); }
        @Override protected boolean canSurvive(BlockState s, LevelReader l, BlockPos p)
        { return !s.getFluidState().isEmpty() && !l.getBlockState(p.below()).is(Blocks.MAGMA_BLOCK) && super.canSurvive(s, l, p); }
        @Override protected boolean isRandomlyTicking(BlockState s) { return s.getValue(BlockStateProperties.AGE_25) < 25; }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c)
        {
            final var fluid = c.getLevel().getFluidState(c.getClickedPos());
            if (fluid.getType() != RiverWater.SALT) return null;
            final BlockState above = c.getLevel().getBlockState(c.getClickedPos().above());
            if (above.is(body()) || above.is(head())) return body().defaultBlockState().setValue(FLUID, GroundFluidBlock.Content.SALT_WATER);
            final BlockState below = c.getLevel().getBlockState(c.getClickedPos().below());
            final int age = below.is(head()) ? Math.min(25, below.getValue(BlockStateProperties.AGE_25) + 1) : c.getLevel().getRandom().nextInt(9);
            return defaultBlockState().setValue(FLUID, GroundFluidBlock.Content.SALT_WATER).setValue(BlockStateProperties.AGE_25, age);
        }
        @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        {
            if (state.getValue(BlockStateProperties.AGE_25) >= 25 || random.nextDouble() >= TFCConfig.SERVER.plantLongGrowthChance.get()) return;
            final BlockPos above = pos.above();
            final BlockState target = level.getBlockState(above);
            if (emptyFluid(target) && target.getFluidState().getType() == RiverWater.SALT)
                level.setBlockAndUpdate(above, state.setValue(BlockStateProperties.AGE_25, state.getValue(BlockStateProperties.AGE_25) + 1));
        }
    }
}
