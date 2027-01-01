/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.stream.Stream;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.dries007.tfc.fabric.world.placement.ClimatePlacement;

record ClimateModifier(ClimatePlacement climate) implements PortPlacement
{
    static final MapCodec<ClimateModifier> CODEC = ClimatePlacement.CODEC.xmap(ClimateModifier::new, ClimateModifier::climate);
    @Override public MapCodec<ClimateModifier> codec() { return CODEC; }
    @Override public Stream<BlockPos> getPositions(PlacementContext context, RandomSource random, BlockPos pos)
    {
        final var site = new Vegetation.Site(context.level(), pos, context.generator().getSeaLevel());
        return site.at(pos).allows(climate, climate.isFuzzy(), random) ? Stream.of(pos) : Stream.empty();
    }
}
