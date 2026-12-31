/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * Fresh, river, salt and spring water are separate fluids, but they are one body of water to look at. The fluid renderers
 * compare fluids by identity, which leaves a step and a visible wall wherever two kinds of water touch.
 */
public final class WaterJoins
{
    /** The fluid to compare by when drawing. Only for rendering: the fluids remain distinct in the world. */
    public static Fluid drawnAs(Fluid fluid)
    {
        return isWater(fluid) ? Fluids.WATER : fluid;
    }

    public static boolean isWater(Fluid fluid)
    {
        return Kinds.WATERS.contains(fluid);
    }

    public static boolean joins(FluidState state, Object fluid)
    {
        return fluid instanceof Fluid other && drawnAs(state.getType()) == drawnAs(other);
    }

    /** Read on first use, which is after registration. */
    private static final class Kinds
    {
        static final Set<Fluid> WATERS = Set.of(Fluids.WATER, RiverWater.RIVER, RiverWater.SALT, RiverWater.FLOWING_SALT,
            fluid("spring_water"), fluid("flowing_spring_water"));

        private static Fluid fluid(String name)
        {
            return BuiltInRegistries.FLUID.getOptional(LFC.id(name)).orElseThrow();
        }
    }
}
