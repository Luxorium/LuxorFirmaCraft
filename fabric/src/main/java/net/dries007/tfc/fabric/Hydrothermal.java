/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.InclusiveRange;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.material.PushReaction;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.function.Consumer;
import net.dries007.tfc.fabric.world.biome.BiomeNoise;

/** TFC magma-driven bubble columns and hydrothermal vent. */
public final class Hydrothermal
{
    private static final TagKey<EntityType<?>> IMMUNE = TagKey.create(Registries.ENTITY_TYPE, LFC.id("bubble_column_immune"));
    private static Block freshwater, saltwater, springwater;

    public static void register()
    {
        LFC.block("hydrothermal_vent", Vent::new);
        freshwater = LFC.blockOnly("freshwater_bubble_column", p -> new Column(p, Kind.FRESH));
        saltwater = LFC.blockOnly("saltwater_bubble_column", p -> new Column(p, Kind.SALT));
        springwater = LFC.blockOnly("spring_water_bubble_column", p -> new Column(p, Kind.SPRING));
        Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, LFC.id("hydrothermal_ocean_ridge"), OceanRidge.CODEC);
        HydrothermalSpring.register();
    }

    private record OceanRidge(int minDistance, int maxDistance) implements PlacementModifier
    {
        static final MapCodec<OceanRidge> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.INT.optionalFieldOf("min_distance", Integer.MIN_VALUE).forGetter(OceanRidge::minDistance),
            Codec.INT.optionalFieldOf("max_distance", Integer.MAX_VALUE).forGetter(OceanRidge::maxDistance)
        ).apply(i, OceanRidge::new));
        @Override public MapCodec<OceanRidge> codec() { return CODEC; }
        @Override public InclusiveRange<Integer> modifyXzDomain(InclusiveRange<Integer> range) { return range; }
        @Override public void modify(PlacementContext context, RandomSource random, BlockPos pos, Consumer<BlockPos> out)
        {
            final double distance = BiomeNoise.getOceanRidgeWarpedEdgeDistanceAndScale(pos.getX(), pos.getZ(), context.level().getSeed(), false).x;
            if (minDistance <= distance && distance <= maxDistance) out.accept(pos);
        }
    }

    private enum Kind { FRESH, SALT, SPRING }
    private static Fluid fluid(Kind kind)
    {
        return switch (kind) {
            case FRESH -> Fluids.WATER;
            case SALT -> RiverWater.SALT;
            case SPRING -> BuiltInRegistries.FLUID.getValue(LFC.id("spring_water"));
        };
    }
    private static Block columnFor(FluidState fluid)
    {
        if (!fluid.isSource()) return null;
        final Fluid type = fluid.getType();
        if (type == Fluids.WATER) return freshwater;
        if (type == RiverWater.SALT) return saltwater;
        if (type == fluid(Kind.SPRING)) return springwater;
        return null;
    }
    private static boolean canExist(BlockState state)
    {
        return state.getBlock() instanceof Column || (!state.isAir() && StoneFalling.isAirOrEmptyFluid(state)
            && columnFor(state.getFluidState()) != null);
    }
    static void updateColumn(LevelAccessor level, BlockPos pos)
    {
        if (!(level.getBlockState(pos).getBlock() instanceof Magma)) return;
        final BlockPos.MutableBlockPos cursor = pos.above().mutable();
        final Block column = columnFor(level.getFluidState(cursor));
        if (column == null) return;
        final BlockState bubbles = column.defaultBlockState().setValue(BubbleColumnBlock.DRAG_DOWN, true);
        while (level.isInsideBuildHeight(cursor.getY()))
        {
            final BlockState current = level.getBlockState(cursor);
            if (!canExist(current) || current.getBlock() instanceof Magma)
            {
                if (current.getBlock() instanceof Column) level.setBlock(cursor, current.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
                break;
            }
            if (!current.is(column)) level.setBlock(cursor, bubbles, Block.UPDATE_ALL);
            cursor.move(Direction.UP);
        }
    }

    static final class Magma extends MagmaBlock
    {
        Magma(Properties p) { super(p); }
        @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved)
        { level.scheduleTick(pos, this, 20); }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighbor, BlockState neighborState, RandomSource random)
        {
            if (direction == Direction.UP && canExist(neighborState)) ticks.scheduleTick(pos, this, 20);
            return state;
        }
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        { Hydrothermal.updateColumn(level, pos); }
    }

    public static boolean isColumn(BlockState state)
    {
        return state.getBlock() instanceof Column;
    }

    private static final class Column extends BubbleColumnBlock
    {
        private final Kind kind;
        Column(Properties p, Kind kind) { super(p.noCollision().replaceable().pushReaction(PushReaction.POPPED).noLootTable()); this.kind = kind; }
        @Override protected FluidState getFluidState(BlockState state) { return ((FlowingFluid) fluid(kind)).getSource(); }
        @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity,
            InsideBlockEffectApplier effects, boolean inside)
        {
            if (!entity.getType().builtInRegistryHolder().is(IMMUNE)) super.entityInside(state, level, pos, entity, effects, inside);
        }
        @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random)
        {
            if (kind == Kind.SPRING && level.isEmptyBlock(pos.above()))
                level.addParticle(Particles.STEAM, pos.getX(), pos.getY() + 1, pos.getZ(), 0, 0, 0);
            if (state.getValue(BubbleColumnBlock.DRAG_DOWN))
                level.addParticle(Particles.BUBBLE_COLUMN_DOWN, pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ(), 0, 0, 0);
            else
            {
                level.addAlwaysVisibleParticle(Particles.BUBBLE_COLUMN_UP, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0.04, 0);
                level.addAlwaysVisibleParticle(Particles.BUBBLE_COLUMN_UP, pos.getX() + random.nextFloat(), pos.getY() + random.nextFloat(), pos.getZ() + random.nextFloat(), 0, 0.04, 0);
            }
        }
        @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
        { Hydrothermal.updateColumn(level, pos); }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighbor, BlockState neighborState, RandomSource random)
        {
            final Fluid fluid = fluid(kind);
            ticks.scheduleTick(pos, fluid, fluid.getTickDelay(level));
            if (!state.canSurvive(level, pos)) return fluid.defaultFluidState().createLegacyBlock();
            if (direction == Direction.DOWN || (direction == Direction.UP && !(neighborState.getBlock() instanceof Column) && canExist(neighborState)))
                ticks.scheduleTick(pos, this, 5);
            return state;
        }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        {
            final Block below = level.getBlockState(pos.below()).getBlock();
            return below instanceof Column || below instanceof Magma;
        }
        @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
        {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL_IMMEDIATE);
            return new ItemStack(BuiltInRegistries.ITEM.getValue(fluid(kind).getBucket().identifier()));
        }
    }

    private static final class Vent extends Block
    {
        Vent(Properties p) { super(p.mapColor(MapColor.COLOR_GRAY).noLootTable().strength(4f)
            .isValidSpawn((state, level, pos, type) -> type.fireImmune())); }
        @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
        { BlockPos below = pos.below(); return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP); }
        @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
            Direction direction, BlockPos neighbor, BlockState neighborState, RandomSource random)
        { return direction == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state; }
        @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random)
        {
            final BlockPos above = pos.above();
            if (level.getBlockState(above).isFaceSturdy(level, above, Direction.DOWN)) return;
            for (int i = 0; i < 1 + random.nextInt(3); i++)
            {
                final float x = random.nextFloat() - random.nextFloat() * 0.5f;
                final float z = random.nextFloat() - random.nextFloat() * 0.5f;
                level.addAlwaysVisibleParticle(Particles.SMOKES.get(2), pos.getX() + 0.5 + x * 0.3f,
                    pos.getY() + 1, pos.getZ() + 0.5 + z * 0.3f, 0, 0.07, 0);
            }
        }
    }
    private Hydrothermal() {}
}
