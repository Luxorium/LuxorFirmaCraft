/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

final class BerryWater
{
    enum Content implements StringRepresentable
    {
        EMPTY, WATER, SALT_WATER;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }
    static final EnumProperty<Content> ALL = EnumProperty.create("fluid", Content.class);
    static final EnumProperty<Content> FRESH = EnumProperty.create("fluid", Content.class, Content.EMPTY, Content.WATER);

    static Content content(FluidState fluid)
    {
        if (!fluid.isSource()) return Content.EMPTY;
        Fluid type = fluid.getType();
        if (type == Fluids.WATER || type == RiverWater.RIVER) return Content.WATER;
        if (type == RiverWater.SALT || type == RiverWater.FLOWING_SALT) return Content.SALT_WATER;
        return Content.EMPTY;
    }
    static FluidState state(Content content)
    {
        return switch (content)
        {
            case EMPTY -> Fluids.EMPTY.defaultFluidState();
            case WATER -> Fluids.WATER.getSource();
            case SALT_WATER -> RiverWater.SALT.defaultFluidState();
        };
    }
    static boolean place(LevelAccessor level, BlockPos pos, BlockState state, EnumProperty<Content> property, FluidState fluid)
    {
        Content value = content(fluid);
        if (state.getValue(property) != Content.EMPTY || value == Content.EMPTY || !property.getPossibleValues().contains(value)) return false;
        if (!level.isClientSide())
        {
            level.setBlock(pos, state.setValue(property, value), Block.UPDATE_ALL);
            FluidState contained = state(value);
            level.scheduleTick(pos, contained.getType(), contained.getType().getTickDelay(level));
        }
        return true;
    }
    static ItemStack pickup(LevelAccessor level, BlockPos pos, BlockState state, EnumProperty<Content> property)
    {
        Content value = state.getValue(property);
        if (value == Content.EMPTY) return ItemStack.EMPTY;
        level.setBlock(pos, state.setValue(property, Content.EMPTY), Block.UPDATE_ALL);
        return value == Content.SALT_WATER ? new ItemStack(LFC.item("bucket/salt_water")) : new ItemStack(Items.WATER_BUCKET);
    }
}
