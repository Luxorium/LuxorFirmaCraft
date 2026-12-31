/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

abstract class StoneFluidBlock extends Block implements LiquidBlockContainer, BucketPickup
{
    protected static final EnumProperty<Content> FLUID = EnumProperty.create("fluid", Content.class);

    protected enum Content implements StringRepresentable
    {
        EMPTY, WATER, LAVA;

        static Content of(FluidState fluid)
        {
            if (fluid.getType() == Fluids.WATER) return WATER;
            if (fluid.getType() == Fluids.LAVA) return LAVA;
            return EMPTY;
        }

        @Override
        public String getSerializedName()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    StoneFluidBlock(Properties properties)
    {
        super(properties.lightLevel(state -> state.getValue(FLUID) == Content.LAVA ? 15 : 0));
        registerDefaultState(defaultBlockState().setValue(FLUID, Content.EMPTY));
    }

    @Override
    protected FluidState getFluidState(BlockState state)
    {
        return switch (state.getValue(FLUID))
        {
            case EMPTY -> Fluids.EMPTY.defaultFluidState();
            case WATER -> Fluids.WATER.getSource();
            case LAVA -> Fluids.LAVA.getSource();
        };
    }

    @Override
    public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    {
        return state.getValue(FLUID) == Content.EMPTY && Content.of(fluid) != Content.EMPTY && fluid.isSource();
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
    {
        if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
        if (!level.isClientSide())
        {
            level.setBlock(pos, state.setValue(FLUID, Content.of(fluid)), UPDATE_ALL);
            level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            level.scheduleTick(pos, this, 5);
        }
        return true;
    }

    @Override
    public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    {
        final Content fluid = state.getValue(FLUID);
        if (fluid == Content.EMPTY) return ItemStack.EMPTY;
        level.setBlock(pos, state.setValue(FLUID, Content.EMPTY), UPDATE_ALL);
        level.scheduleTick(pos, this, 20);
        return new ItemStack(fluid == Content.LAVA ? Items.LAVA_BUCKET : Items.WATER_BUCKET);
    }

    @Override
    public Optional<SoundEvent> getPickupSound()
    {
        return Optional.empty();
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state)
    {
        return state.getFluidState().isRandomlyTicking();
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        state.getFluidState().randomTick(level, pos, random);
    }
}
