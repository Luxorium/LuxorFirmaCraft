/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.stream.Collectors;
import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.objects.ObjectArraySet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.dries007.tfc.fabric.world.biome.RegionBiomeSource;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.biome.NoiseBiomeChunk;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

final class VegetationDecoration
{
    private static final Map<BiomeSource, List<FeatureSorter.StepFeatureData>> FEATURES = Collections.synchronizedMap(new WeakHashMap<>());

    static void apply(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, TFCChunkGenerator generator)
    {
        final ChunkPos chunkPos = chunk.getPos();
        final SectionPos section = SectionPos.of(chunkPos, level.getMinSectionY());
        final BlockPos origin = section.origin();
        final RegionBiomeSource source = (RegionBiomeSource) generator.getBiomeSource();
        final List<FeatureSorter.StepFeatureData> ordered;
        synchronized (FEATURES)
        {
            ordered = FEATURES.computeIfAbsent(source, key -> FeatureSorter.buildFeaturesPerStep(
                List.copyOf(key.possibleBiomes()), biome -> biome.value().getGenerationSettings().features(), true));
        }
        final Map<Integer, List<Structure>> structuresByStep = level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
            .stream().collect(Collectors.groupingBy(structure -> structure.step().ordinal()));
        final Set<Holder<Biome>> adjacent = new ObjectArraySet<>();
        ChunkPos.rangeClosed(chunkPos, 1).forEach(pos -> {
            final ChunkAccess neighbor = level.getChunk(pos.x(), pos.z());
            final NoiseBiomeChunk noise = neighbor instanceof ProtoChunk proto ? proto.getNoiseBiomeChunk() : null;
            if (noise != null)
            {
                for (int y = neighbor.getMinSectionY(); y < neighbor.getMinSectionY() + neighbor.getSections().length; y++)
                    noise.getSection(y).getAll(adjacent::add);
            }
            else
            {
                // Full chunks store zoomed biomes. The 1.21 feature schedule used the
                // original 4x4 quart columns, which are independent of height in TFC.
                final int startX = QuartPos.fromSection(pos.x()), startZ = QuartPos.fromSection(pos.z());
                for (int z = 0; z < 4; z++)
                    for (int x = 0; x < 4; x++)
                        adjacent.add(source.getBiome(startX + x, startZ + z));
            }
        });
        adjacent.retainAll(source.possibleBiomes());
        final WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(0L));
        final long base = hash(origin);
        final FeaturePlacer placer = new FeaturePlacer(level, generator);
        final var bounds = chunk.getHeightAccessorForGeneration();
        final BoundingBox writable = new BoundingBox(chunkPos.getMinBlockX(), bounds.getMinY() + 1, chunkPos.getMinBlockZ(),
            chunkPos.getMaxBlockX(), bounds.getMaxY(), chunkPos.getMaxBlockZ());
        try
        {
            CaveMask.get(chunk); // Snapshot before structures or earlier features alter carved cells.
            for (int step = 0; step < Math.max(GenerationStep.Decoration.values().length, ordered.size()); step++)
            {
                if (structures.shouldGenerateStructures())
                {
                    int index = 0;
                    for (Structure structure : structuresByStep.getOrDefault(step, List.of()))
                    {
                        seed(random, base, index++, step);
                        for (var start : structures.startsForStructure(section.x(), section.z(), structure))
                            start.placeInChunk(level, structures, generator, random, writable, chunkPos);
                    }
                }
                if (step >= ordered.size()) continue;
                final FeatureSorter.StepFeatureData order = ordered.get(step);
                final IntSet indices = new IntArraySet();
                for (Holder<Biome> biome : adjacent)
                {
                    final var byStep = biome.value().getGenerationSettings().features();
                    if (step >= byStep.size()) continue;
                    byStep.get(step).stream().map(Holder::value).forEach(feature -> indices.add(order.indexMapping().applyAsInt(feature)));
                }
                final int[] sorted = indices.toIntArray();
                Arrays.sort(sorted);
                for (int index : sorted)
                {
                    seed(random, base, index, step);
                    placer.placeWithBiomeCheck(order.features().get(index), random, origin);
                }
            }
        }
        finally { CaveMask.clear(chunk); level.setCurrentlyGenerating(null); }
    }

    private static long hash(BlockPos pos)
    {
        long value = 128739412341L ^ ((long) pos.getX() * 501125321) ^ ((long) pos.getY() * 1136930381) ^ pos.getZ();
        value *= 0x27d4eb2d;
        return (int) value;
    }

    private static void seed(WorldgenRandom random, long base, int index, int step)
    {
        random.setSeed(base);
        final long seed = (index * random.nextLong() * 203704237L) ^ (step * random.nextLong() * 758031792L) ^ base;
        random.setSeed(seed);
    }
}
