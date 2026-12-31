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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FlowingFluid;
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
import net.dries007.tfc.fabric.world.river.Flow;

abstract class StoneFluidBlock extends Block implements LiquidBlockContainer, BucketPickup
{
    // Spikes use WATER_AND_LAVA upstream; aqueducts also admit spring water.
    protected static final EnumProperty<Content> FLUID = EnumProperty.create("fluid", Content.class, content -> content != Content.SPRING_WATER);
    protected static final EnumProperty<Content> AQUEDUCT_FLUID = EnumProperty.create("fluid", Content.class, content -> content.flow == null);

    private static EnumProperty<Content> property(BlockState state)
    {
        return state.hasProperty(AQUEDUCT_FLUID) ? AQUEDUCT_FLUID : FLUID;
    }

    private static Fluid spring()
    {
        return BuiltInRegistries.FLUID.getOptional(LFC.id("spring_water")).orElse(Fluids.EMPTY);
    }

    protected enum Content implements StringRepresentable
    {
        EMPTY(null), WATER(null), SALT_WATER(null), SPRING_WATER(null), LAVA(null),
        RIVER_E(Flow.EEE), RIVER_NEE(Flow.NEE), RIVER_NE(Flow.N_E), RIVER_NNE(Flow.NNE), RIVER_N(Flow.NNN),
        RIVER_NNW(Flow.NNW), RIVER_NW(Flow.N_W), RIVER_NWW(Flow.NWW), RIVER_W(Flow.WWW),
        RIVER_SWW(Flow.SWW), RIVER_SW(Flow.S_W), RIVER_SSW(Flow.SSW), RIVER_S(Flow.SSS),
        RIVER_SSE(Flow.SSE), RIVER_SE(Flow.S_E), RIVER_SEE(Flow.SEE), RIVER_NONE(Flow.NONE);
        final Flow flow;
        Content(Flow flow) { this.flow=flow; }

        static Content of(FluidState fluid)
        {
            if (fluid.getType() == Fluids.WATER) return WATER;
            if (fluid.getType() == RiverWater.RIVER && fluid.hasProperty(RiverWater.FLOW))
                for (Content content:values()) if(content.flow==fluid.getValue(RiverWater.FLOW)) return content;
            if (fluid.getType() == RiverWater.SALT || fluid.getType() == RiverWater.FLOWING_SALT) return SALT_WATER;
            if (fluid.getType() == spring() || fluid.getType() == BuiltInRegistries.FLUID.getOptional(LFC.id("flowing_spring_water")).orElse(Fluids.EMPTY))
                return fluid.isEmpty() ? EMPTY : SPRING_WATER;
            if (fluid.getType() == Fluids.LAVA) return LAVA;
            return EMPTY;
        }

        @Override
        public String getSerializedName()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static Content contentFor(BlockState state, FluidState fluid)
    {
        final Content content=Content.of(fluid);
        return state.hasProperty(AQUEDUCT_FLUID) && content.flow!=null ? Content.WATER : content;
    }

    StoneFluidBlock(Properties properties)
    {
        super(properties.lightLevel(state -> state.getValue(property(state)) == Content.LAVA ? 15 : 0));
        registerDefaultState(defaultBlockState().setValue(property(defaultBlockState()), Content.EMPTY));
    }

    /** Match upstream fillWithFluid: never discard an unsupported fluid during chiseling. */
    static BlockState fillForPlacement(BlockState result, FluidState fluid)
    {
        if (result.getFluidState().equals(fluid)) return result;
        final var property = result.hasProperty(AQUEDUCT_FLUID) ? AQUEDUCT_FLUID : result.hasProperty(FLUID) ? FLUID : null;
        if (property != null)
        {
            final Content content = contentFor(result,fluid);
            return (fluid.isEmpty() || content != Content.EMPTY) && property.getPossibleValues().contains(content)
                ? result.setValue(property, content) : null;
        }
        if (result.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED))
        {
            if (fluid.isEmpty()) return result.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, false);
            if (fluid.getType() == Fluids.WATER) return result.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true);
        }
        return null;
    }

    @Override
    protected FluidState getFluidState(BlockState state)
    {
        final Content content=state.getValue(property(state));
        if(content.flow!=null) return RiverWater.RIVER.defaultFluidState().setValue(RiverWater.FLOW,content.flow);
        return switch (content)
        {
            case EMPTY -> Fluids.EMPTY.defaultFluidState();
            case WATER -> Fluids.WATER.getSource();
            case SALT_WATER -> ((net.minecraft.world.level.material.FlowingFluid) java.util.Objects.requireNonNull(RiverWater.SALT)).getSource();
            case SPRING_WATER -> ((FlowingFluid) spring()).getSource();
            case LAVA -> Fluids.LAVA.getSource();
            default -> throw new IllegalStateException("Unexpected river content " + content);
        };
    }

    @Override
    public boolean canPlaceLiquid(LivingEntity entity, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid)
    {
        final Content content = contentFor(state,fluid);
        return state.getValue(property(state)) == Content.EMPTY && content != Content.EMPTY
            && property(state).getPossibleValues().contains(content) && fluid.isSource();
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid)
    {
        if (!canPlaceLiquid(null, level, pos, state, fluid)) return false;
        if (!level.isClientSide())
        {
            if (!level.setBlock(pos, state.setValue(property(state), contentFor(state,fluid)), UPDATE_ALL)) return false;
            level.scheduleTick(pos, fluid.getType(), fluid.getType().getTickDelay(level));
            level.scheduleTick(pos, this, 5);
        }
        return true;
    }

    @Override
    public ItemStack pickupBlock(LivingEntity entity, LevelAccessor level, BlockPos pos, BlockState state)
    {
        final Content fluid = state.getValue(property(state));
        if (fluid == Content.EMPTY) return ItemStack.EMPTY;
        if (!level.setBlock(pos, state.setValue(property(state), Content.EMPTY), UPDATE_ALL)) return ItemStack.EMPTY;
        level.scheduleTick(pos, this, 20);
        return new ItemStack(fluid == Content.LAVA ? Items.LAVA_BUCKET : fluid == Content.SALT_WATER ? LFC.item("bucket/salt_water") : fluid == Content.SPRING_WATER ? LFC.item("bucket/spring_water") : Items.WATER_BUCKET);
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
