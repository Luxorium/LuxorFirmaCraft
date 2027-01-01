/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.google.common.collect.Iterators;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

/** The parts of TFC's Helpers that its features use. */
final class Helpers
{
    static final Direction[] DIRECTIONS = Direction.values();

    static ChunkPos chunkPos(BlockPos pos) { return ChunkPos.containing(pos); }
    static RandomSource fork(RandomSource random) { return new XoroshiroRandomSource(random.nextLong(), random.nextLong()); }
    static <K, V> V getRandomValue(Map<K, V> map, RandomSource random) { return Iterators.get(map.values().iterator(), random.nextInt(map.size())); }
    static int hash(long salt, BlockPos pos)
    {
        final long hash = salt ^ (pos.getX() * 501125321L) ^ (pos.getY() * 1136930381L) ^ pos.getZ();
        return (int) (hash * 0x27d4eb2d);
    }
    static boolean isBlock(BlockState state, Block block) { return state.is(block); }
    static boolean isBlock(BlockState state, TagKey<Block> tag) { return state.is(tag); }
    static boolean isBlock(Block block, TagKey<Block> tag) { return block.builtInRegistryHolder().is(tag); }
    static boolean isFluid(FluidState state, TagKey<Fluid> tag) { return state.is(tag); }
    static boolean isFluid(Fluid fluid, TagKey<Fluid> tag) { return fluid.builtInRegistryHolder().is(tag); }
    static Optional<Block> randomBlock(TagKey<Block> tag, RandomSource random) { return BuiltInRegistries.BLOCK.getRandomElementOf(tag, random).map(Holder::value); }
    static int uniform(RandomSource random, int min, int max) { return net.dries007.tfc.fabric.util.Helpers.uniform(random, min, max); }
    static float uniform(RandomSource random, float min, float max) { return net.dries007.tfc.fabric.util.Helpers.uniform(random, min, max); }
    static int triangle(RandomSource random, int range) { return net.dries007.tfc.fabric.util.Helpers.triangle(random, range); }
    static float triangle(RandomSource random, float delta) { return net.dries007.tfc.fabric.util.Helpers.triangle(random, delta); }
    static float triangle(RandomSource random) { return net.dries007.tfc.fabric.util.Helpers.triangle(random); }
    static <T> List<T> uniqueRandomSample(List<T> list, int n, RandomSource random)
    {
        final int length = list.size();
        if (length < n) throw new IllegalArgumentException("Cannot select n=" + n + " from a list of size = " + length);
        for (int i = length - 1; i >= length - n; --i) Collections.swap(list, i, random.nextInt(i + 1));
        return list.subList(length - n, length);
    }
    private Helpers() {}
}
