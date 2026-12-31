/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

interface CropFreshWater extends LiquidBlockContainer, BucketPickup
{
    static boolean fresh(FluidState fluid)
    { return fluid.isSource() && (fluid.getType() == Fluids.WATER || fluid.getType() == RiverWater.RIVER); }
    @Override default boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    { return state.hasProperty(CropState.FLUID) && state.getValue(CropState.FLUID) == CropState.Fluid.EMPTY && fresh(fluid); }
    @Override default boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
    {
        if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
        if (!level.isClientSide())
        {
            level.setBlock(pos, state.setValue(CropState.FLUID, CropState.Fluid.WATER), Block.UPDATE_ALL);
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return true;
    }
    @Override default ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    {
        if (!state.hasProperty(CropState.FLUID) || state.getValue(CropState.FLUID) == CropState.Fluid.EMPTY) return ItemStack.EMPTY;
        if (!level.setBlock(pos, state.setValue(CropState.FLUID, CropState.Fluid.EMPTY), Block.UPDATE_ALL)) return ItemStack.EMPTY;
        return new ItemStack(Items.WATER_BUCKET);
    }
    @Override default Optional<SoundEvent> getPickupSound() { return Optional.empty(); }
}
