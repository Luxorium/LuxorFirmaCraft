/* Adapted from TFC's FluidHelpers and MixingFluid, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import it.unimi.dsi.fastutil.objects.Object2IntArrayMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.dries007.tfc.fabric.mixin.FlowingFluidAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.WaterFluid;

/** Fresh, salt, river and spring water flow into each other, and whichever is deepest wins. So do dyes, drinks and other thin liquids. */
public final class FluidMixing
{
    private static final TagKey<Fluid> INFINITE = TagKey.create(Registries.FLUID, LFC.id("any_infinite_water"));
    private static final TagKey<Fluid> MIXABLE = TagKey.create(Registries.FLUID, LFC.id("mixable"));
    private static final Map<Fluid, Fluid> PAIRS = new IdentityHashMap<>();

    static void pair(Fluid still, Fluid flowing)
    {
        PAIRS.put(still, flowing);
        PAIRS.put(flowing, still);
    }

    /** Upstream mixing fluids treat infinite water as equivalent, in this direction only. */
    public static boolean same(Fluid a, Fluid b)
    {
        return a == b || PAIRS.get(a) == b || a instanceof WaterFluid && a != Liquids.MILK && b.builtInRegistryHolder().is(INFINITE);
    }

    public static boolean handles(Fluid fluid)
    {
        // TFC's own thin liquids use MixingFluid directly; other fluids opt in via the tag.
        return fluid instanceof WaterFluid && fluid != Liquids.MILK || fluid.builtInRegistryHolder().is(MIXABLE);
    }

    public static FluidState flowInto(FlowingFluid self, ServerLevel level, BlockPos pos, BlockState state, int dropOff)
    {
        int deepest = 0, sources = 0;
        FlowingFluid deepestFluid = self;
        final Object2IntArrayMap<FlowingFluid> sourcesByFluid = new Object2IntArrayMap<>(2);
        for (Direction direction : Direction.Plane.HORIZONTAL)
        {
            final BlockPos side = pos.relative(direction);
            final BlockState sideState = level.getBlockState(side);
            final FluidState fluid = sideState.getFluidState();
            if (!(fluid.getType() instanceof FlowingFluid flowing) || !FlowingFluidAccess.tfc$canPassThroughWall(direction, level, pos, state, side, sideState)) continue;
            if (fluid.isSource() && ((FlowingFluidAccess) flowing).tfc$canConvertToSource(level) && !WorldRules.isNotSource(level, side))
            {
                sources++;
                sourcesByFluid.mergeInt(flowing, 1, Integer::sum);
            }
            if (fluid.getAmount() > deepest || fluid.getAmount() == deepest && same(self, flowing))
            {
                deepest = fluid.getAmount();
                deepestFluid = flowing;
            }
        }
        if (sources >= 2)
        {
            final BlockState below = level.getBlockState(pos.below());
            final FluidState belowFluid = below.getFluidState();
            if (belowFluid.isSource() && belowFluid.getType() instanceof FlowingFluid flowing && sourcesByFluid.getInt(flowing) >= 2) return source(level, pos, flowing);
            if (below.isSolid())
            {
                // Two sources of the same fluid make another one, but it takes three to replace a different fluid.
                FlowingFluid most = self;
                int count = 0;
                for (var entry : sourcesByFluid.object2IntEntrySet())
                {
                    if (entry.getIntValue() > count || entry.getKey() == self)
                    {
                        count = entry.getIntValue();
                        most = entry.getKey();
                    }
                }
                if (count >= 3 || count >= 2 && same(self, most)) return source(level, pos, most);
            }
        }
        final BlockPos above = pos.above();
        final BlockState aboveState = level.getBlockState(above);
        if (aboveState.getFluidState().getType() instanceof FlowingFluid flowing && FlowingFluidAccess.tfc$canPassThroughWall(Direction.UP, level, pos, state, above, aboveState)) return flowing.getFlowing(8);
        final int amount = deepest - dropOff;
        return amount <= 0 ? Fluids.EMPTY.defaultFluidState() : deepestFluid.getFlowing(amount);
    }

    private static FluidState source(ServerLevel level, BlockPos pos, FlowingFluid fluid)
    {
        return fluid == RiverWater.RIVER ? RiverWater.source(level, pos) : fluid.getSource();
    }

    private FluidMixing() {}
}
