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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

interface WoodWater extends LiquidBlockContainer, BucketPickup
{
    enum Content implements StringRepresentable
    {
        EMPTY, WATER, SALT_WATER;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    EnumProperty<Content> FLUID = EnumProperty.create("fluid", Content.class);

    static Content of(FluidState fluid)
    {
        if (fluid.isSourceOfType(Fluids.WATER)) return Content.WATER;
        if (RiverWater.SALT != null && fluid.isSourceOfType(RiverWater.SALT)) return Content.SALT_WATER;
        return Content.EMPTY;
    }

    static FluidState fluid(BlockState state)
    {
        return switch (state.getValue(FLUID))
        {
            case EMPTY -> Fluids.EMPTY.defaultFluidState();
            case WATER -> Fluids.WATER.getSource();
            case SALT_WATER -> RiverWater.SALT == null ? Fluids.WATER.getSource() : ((FlowingFluid) RiverWater.SALT).getSource();
        };
    }

    @Override
    default boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    {
        return state.getValue(FLUID) == Content.EMPTY && of(fluid) != Content.EMPTY;
    }

    @Override
    default boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
    {
        if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
        if (!level.isClientSide())
        {
            level.setBlock(pos, state.setValue(FLUID, of(fluid)), Block.UPDATE_ALL);
            level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
        }
        return true;
    }

    @Override
    default ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    {
        final Content content = state.getValue(FLUID);
        if (content == Content.EMPTY) return ItemStack.EMPTY;
        level.setBlock(pos, state.setValue(FLUID, Content.EMPTY), Block.UPDATE_ALL);
        return new ItemStack(content == Content.WATER ? Items.WATER_BUCKET : LFC.item("bucket/salt_water"));
    }

    @Override default Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
}
