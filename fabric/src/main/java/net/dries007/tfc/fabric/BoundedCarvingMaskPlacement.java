/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.stream.IntStream;
import java.util.stream.Stream;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.InclusiveRange;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

record BoundedCarvingMaskPlacement(VerticalAnchor minY, VerticalAnchor maxY, String step) implements PortPlacement
{
    private static final Codec<String> AIR = Codec.STRING.validate(s -> s.equals("air") ? DataResult.success(s) : DataResult.error(() -> "Unsupported carving step: " + s));
    static final MapCodec<BoundedCarvingMaskPlacement> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        VerticalAnchor.CODEC.optionalFieldOf("min_y", VerticalAnchor.bottom()).forGetter(BoundedCarvingMaskPlacement::minY),
        VerticalAnchor.CODEC.optionalFieldOf("max_y", VerticalAnchor.top()).forGetter(BoundedCarvingMaskPlacement::maxY),
        AIR.fieldOf("step").forGetter(BoundedCarvingMaskPlacement::step)
    ).apply(i, BoundedCarvingMaskPlacement::new));
    @Override public MapCodec<BoundedCarvingMaskPlacement> codec() { return CODEC; }
    @Override public InclusiveRange<Integer> modifyXzDomain(InclusiveRange<Integer> range)
    { return new InclusiveRange<>(range.minInclusive() - 15, range.maxInclusive() + 15); }
    @Override public Stream<BlockPos> getPositions(PlacementContext context, RandomSource random, BlockPos pos)
    {
        final var chunk = context.level().getChunk(pos);
        final var mask = CaveMask.get(chunk);
        final int min = minY.resolveY(context.verticalAnchorContext()), max = maxY.resolveY(context.verticalAnchorContext());
        final int x = chunk.getPos().getMinBlockX(), z = chunk.getPos().getMinBlockZ();
        return mask.bits().stream().filter(bit -> { int y = mask.minY() + (bit >> 8); return y >= min && y <= max; })
            .mapToObj(bit -> new BlockPos(x + (bit & 15), mask.minY() + (bit >> 8), z + ((bit >> 4) & 15)));
    }
}
