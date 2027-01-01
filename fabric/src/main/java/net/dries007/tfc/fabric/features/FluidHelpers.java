/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import net.dries007.tfc.fabric.WorldTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

final class FluidHelpers
{
    /** Null if the block cannot hold the fluid. */
    static @Nullable BlockState fillWithFluid(BlockState state, Fluid fluid)
    {
        // A still source takes the place of flowing fluid of the same kind
        if (state.getFluidState().getType() == fluid && !state.getFluidState().isSource() && isEmptyFluid(state)) return fluid.defaultFluidState().createLegacyBlock();
        return WorldTypes.fill(state, fluid);
    }
    static @Nullable BlockState fillWithFluid(BlockState state, FluidState fluid) 
    {
        if (!fluid.isEmpty() && !fluid.isSource()) return null;
        final BlockState filled = fillWithFluid(state, fluid.getType());
        if (fluid.isEmpty() || filled != null && filled.getFluidState() == fluid) return filled;
        // Keep the direction of river water
        for (BlockState candidate : state.getBlock().getStateDefinition().getPossibleStates())
            if (candidate.getFluidState() == fluid && matches(filled == null ? state : filled, candidate)) return candidate;
        return filled;
    }
    /** Whether only the fluid differs. */
    private static boolean matches(BlockState state, BlockState candidate)
    {
        for (var property : state.getProperties())
            if (!property.getName().equals("fluid") && !property.getName().equals("flow") && !state.getValue(property).equals(candidate.getValue(property))) return false;
        return true;
    }
    static boolean same(Fluid first, Fluid second) { return first == second || WorldTypes.isSalt(first) && WorldTypes.isSalt(second); }
    static boolean isAirOrEmptyFluid(BlockState state)
    {
        return state.isAir() || state.getBlock() == state.getFluidState().getType().defaultFluidState().createLegacyBlock().getBlock();
    }
    static boolean isEmptyFluid(BlockState state) { return !state.getFluidState().isEmpty() && isAirOrEmptyFluid(state); }
    private FluidHelpers() {}
}
