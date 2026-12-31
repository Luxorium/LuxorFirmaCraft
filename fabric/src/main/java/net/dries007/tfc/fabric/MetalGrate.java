/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;

final class MetalGrate extends Block implements LiquidBlockContainer, BucketPickup
{
    enum Fluid implements StringRepresentable
    {
        EMPTY, WATER, SALT_WATER, SPRING_WATER, LAVA;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
        static Fluid of(FluidState state)
        {
            if (state.isEmpty()) return EMPTY;
            if (!state.isSource()) return null;
            if (state.getType() == Fluids.WATER || state.getType() == RiverWater.RIVER) return WATER;
            if (state.getType() == RiverWater.SALT || state.getType() == RiverWater.FLOWING_SALT) return SALT_WATER;
            if (state.getType() == Fluids.LAVA) return LAVA;
            return null;
        }
        FluidState state()
        {
            return switch (this)
            {
                case EMPTY -> Fluids.EMPTY.defaultFluidState();
                case WATER, SPRING_WATER -> Fluids.WATER.getSource();
                case SALT_WATER -> RiverWater.SALT.defaultFluidState();
                case LAVA -> Fluids.LAVA.getSource();
            };
        }
    }
    static final EnumProperty<Fluid> FLUID = EnumProperty.create("fluid", Fluid.class);
    private final boolean ages;
    private final float resistance;

    MetalGrate(Properties p, MapColor color, boolean ages, float resistance)
    {
        super(properties(p, color, ages));
        this.ages = ages;
        this.resistance = resistance;
        registerDefaultState(defaultBlockState().setValue(FLUID, Fluid.EMPTY));
    }
    private static Properties properties(Properties p, MapColor color, boolean ages)
    {
        if (ages) p.randomTicks();
        return p.mapColor(color).instrument(NoteBlockInstrument.IRON_XYLOPHONE).requiresCorrectToolForDrops()
            .strength(5, 6).sound(BlockSoundSets.COPPER_GRATE).noOcclusion()
            .isValidSpawn((s,l,pos,e) -> false).isRedstoneConductor((s,l,pos) -> false)
            .isSuffocating((s,l,pos) -> false).isViewBlocking((s,l,pos,context) -> false)
            .lightLevel(s -> s.getValue(FLUID) == Fluid.LAVA ? 15 : 0);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FLUID); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c)
    {
        final Fluid fluid = Fluid.of(c.getLevel().getFluidState(c.getClickedPos()));
        return defaultBlockState().setValue(FLUID, fluid == null ? Fluid.EMPTY : fluid);
    }
    @Override protected FluidState getFluidState(BlockState state) { return state.getValue(FLUID).state(); }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        final FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) ticks.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
    }
    @Override protected boolean isRandomlyTicking(BlockState state) { return ages || state.getFluidState().isRandomlyTicking(); }
    @Override protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (state.getFluidState().isRandomlyTicking()) state.getFluidState().randomTick(level, pos, random);
        if (ages) MetalBlocks.weather(state, level, pos, random, resistance);
    }
    @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    { final Fluid content = Fluid.of(fluid); return state.getValue(FLUID) == Fluid.EMPTY && content != null && content != Fluid.EMPTY; }
    @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
    {
        if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
        if (!level.isClientSide())
        {
            if (!level.setBlock(pos, state.setValue(FLUID, Fluid.of(fluid)), UPDATE_ALL)) return false;
            level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        }
        return true;
    }
    @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    {
        final Fluid fluid = state.getValue(FLUID);
        if (fluid == Fluid.EMPTY || !level.setBlock(pos, state.setValue(FLUID, Fluid.EMPTY), UPDATE_ALL)) return ItemStack.EMPTY;
        return new ItemStack(fluid == Fluid.LAVA ? Items.LAVA_BUCKET : fluid == Fluid.SALT_WATER ? LFC.item("bucket/salt_water") : Items.WATER_BUCKET);
    }
    @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
}
