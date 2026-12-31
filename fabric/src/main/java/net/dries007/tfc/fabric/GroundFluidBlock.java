/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import net.dries007.tfc.fabric.world.river.Flow;

abstract class GroundFluidBlock extends Block implements LiquidBlockContainer, BucketPickup
{
    // The original empty/water/salt_water values remain unchanged for existing saves.
    // River directions use distinct values so picking up the cover restores the current.
    enum Content implements StringRepresentable
    {
        EMPTY(null), WATER(null), SALT_WATER(null), FLOWING_SALT_WATER(null),
        RIVER_E(Flow.EEE), RIVER_NEE(Flow.NEE), RIVER_NE(Flow.N_E), RIVER_NNE(Flow.NNE), RIVER_N(Flow.NNN),
        RIVER_NNW(Flow.NNW), RIVER_NW(Flow.N_W), RIVER_NWW(Flow.NWW), RIVER_W(Flow.WWW),
        RIVER_SWW(Flow.SWW), RIVER_SW(Flow.S_W), RIVER_SSW(Flow.SSW), RIVER_S(Flow.SSS),
        RIVER_SSE(Flow.SSE), RIVER_SE(Flow.S_E), RIVER_SEE(Flow.SEE), RIVER_NONE(Flow.NONE);

        private final Flow flow;
        Content(Flow flow) { this.flow = flow; }
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }

        static Content of(FluidState fluid)
        {
            if (fluid.isEmpty()) return EMPTY;
            if (!fluid.isSource()) return null;
            if (fluid.getType() == Fluids.WATER) return WATER;
            if (fluid.getType() == RiverWater.SALT) return SALT_WATER;
            if (fluid.getType() == RiverWater.FLOWING_SALT) return FLOWING_SALT_WATER;
            if (fluid.getType() == RiverWater.RIVER && fluid.hasProperty(RiverWater.FLOW))
            {
                final Flow flow = fluid.getValue(RiverWater.FLOW);
                for (Content content : values()) if (content.flow == flow) return content;
            }
            return null;
        }

        boolean fresh() { return this == WATER || flow != null; }

        FluidState state()
        {
            if (this == EMPTY) return Fluids.EMPTY.defaultFluidState();
            if (this == WATER) return Fluids.WATER.getSource();
            if (this == SALT_WATER) return RiverWater.SALT.defaultFluidState();
            if (this == FLOWING_SALT_WATER) return RiverWater.FLOWING_SALT.defaultFluidState();
            return RiverWater.RIVER.defaultFluidState().setValue(RiverWater.FLOW, flow);
        }

        ItemStack bucket()
        {
            return new ItemStack(this == SALT_WATER || this == FLOWING_SALT_WATER ? LFC.item("bucket/salt_water") : Items.WATER_BUCKET);
        }
    }

    static final EnumProperty<Content> FLUID = EnumProperty.create("fluid", Content.class);
    GroundFluidBlock(Properties properties) { super(properties); }

    static BlockState withPlacementFluid(BlockState state, FluidState fluid)
    {
        final Content content = Content.of(fluid);
        return content == null ? null : state.setValue(FLUID, content);
    }

    @Override protected FluidState getFluidState(BlockState state) { return state.getValue(FLUID).state(); }
    @Override public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    {
        final Content content = Content.of(fluid);
        return state.getValue(FLUID) == Content.EMPTY && content != null && content != Content.EMPTY;
    }
    @Override public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
    {
        if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
        if (!level.isClientSide())
        {
            level.setBlock(pos, state.setValue(FLUID, Content.of(fluid)), UPDATE_ALL);
            level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        }
        return true;
    }
    @Override public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    {
        final Content content = state.getValue(FLUID);
        if (content == Content.EMPTY) return ItemStack.EMPTY;
        level.setBlock(pos, state.setValue(FLUID, Content.EMPTY), UPDATE_ALL);
        return content.bucket();
    }
    @Override public Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
}
