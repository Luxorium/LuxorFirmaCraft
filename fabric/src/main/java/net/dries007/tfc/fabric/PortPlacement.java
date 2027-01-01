/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;

interface PortPlacement extends PlacementModifier
{
    Stream<BlockPos> getPositions(PlacementContext context, RandomSource random, BlockPos pos);
    @Override default void modify(PlacementContext context, RandomSource random, BlockPos pos, Consumer<BlockPos> output)
    { getPositions(context, random, pos).forEachOrdered(output); }
    @Override default InclusiveRange<Integer> modifyXzDomain(InclusiveRange<Integer> range) { return range; }
}
