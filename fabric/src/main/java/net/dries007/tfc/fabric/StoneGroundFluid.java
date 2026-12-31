/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.dries007.tfc.fabric.world.river.Flow;

abstract class StoneGroundFluid extends Block implements LiquidBlockContainer, BucketPickup
{
    enum Content implements StringRepresentable
    {
        EMPTY(null), WATER(null), SALT_WATER(null),
        RIVER_E(Flow.EEE), RIVER_NEE(Flow.NEE), RIVER_NE(Flow.N_E), RIVER_NNE(Flow.NNE), RIVER_N(Flow.NNN),
        RIVER_NNW(Flow.NNW), RIVER_NW(Flow.N_W), RIVER_NWW(Flow.NWW), RIVER_W(Flow.WWW),
        RIVER_SWW(Flow.SWW), RIVER_SW(Flow.S_W), RIVER_SSW(Flow.SSW), RIVER_S(Flow.SSS),
        RIVER_SSE(Flow.SSE), RIVER_SE(Flow.S_E), RIVER_SEE(Flow.SEE), RIVER_NONE(Flow.NONE);
        final Flow flow;
        Content(Flow flow) { this.flow=flow; }
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
        boolean fresh() { return this==WATER || flow!=null; }
        FluidState state()
        {
            if(this==EMPTY)return Fluids.EMPTY.defaultFluidState();
            if(this==WATER)return Fluids.WATER.getSource();
            if(this==SALT_WATER)return ((FlowingFluid)java.util.Objects.requireNonNull(RiverWater.SALT)).getSource();
            return RiverWater.RIVER.defaultFluidState().setValue(RiverWater.FLOW,flow);
        }
    }

    static final EnumProperty<Content> FLUID = EnumProperty.create("fluid", Content.class);
    // Retain alpha saves and existing worldgen paths that used the vanilla property.
    static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    StoneGroundFluid(Properties properties)
    {
        super(properties);
    }

    static Content contentOf(FluidState fluid)
    {
        if (fluid.getType() == Fluids.WATER) return Content.WATER;
        if (fluid.getType() == RiverWater.RIVER && fluid.hasProperty(RiverWater.FLOW))
            for(Content content:Content.values()) if(content.flow==fluid.getValue(RiverWater.FLOW)) return content;
        if (fluid.getType() == RiverWater.SALT || fluid.getType() == RiverWater.FLOWING_SALT) return Content.SALT_WATER;
        return Content.EMPTY;
    }

    static boolean canContain(FluidState fluid)
    {
        return fluid.isSource() && contentOf(fluid) != Content.EMPTY;
    }

    static BlockState fillForPlacement(BlockState state, FluidState fluid)
    {
        if (!state.hasProperty(FLUID) || fluid.isEmpty()) return state;
        if (!canContain(fluid)) return null;
        final Content content = contentOf(fluid);
        return state.setValue(FLUID, content).setValue(WATERLOGGED, content.fresh());
    }

    private static Content content(BlockState state)
    {
        final Content content = state.getValue(FLUID);
        return content == Content.EMPTY && state.getValue(WATERLOGGED) ? Content.WATER : content;
    }

    @Override
    protected FluidState getFluidState(BlockState state)
    {
        return content(state).state();
    }

    @Override
    public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    {
        if (content(state) == Content.EMPTY && canContain(fluid)) return true;
        return contentOf(fluid) == Content.EMPTY && fluid.getType() instanceof FlowingFluid;
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
    {
        if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
        if (!level.isClientSide())
        {
            if (canContain(fluid) && content(state) == Content.EMPTY)
            {
                if (!level.setBlock(pos, fillForPlacement(state, fluid), UPDATE_ALL)) return false;
                level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            }
            else
            {
                level.destroyBlock(pos, true);
                level.setBlock(pos, fluid.createLegacyBlock(), UPDATE_ALL);
            }
        }
        return true;
    }

    @Override
    public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    {
        final Content content = content(state);
        if (content == Content.EMPTY || !level.setBlock(pos, state.setValue(FLUID, Content.EMPTY).setValue(WATERLOGGED, false), UPDATE_ALL)) return ItemStack.EMPTY;
        return new ItemStack(content == Content.SALT_WATER ? LFC.item("bucket/salt_water") : Items.WATER_BUCKET);
    }

    @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
}
