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
import java.util.TreeMap;
import java.util.stream.Collectors;
import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.objects.ObjectArraySet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.biome.NoiseBiomeChunk;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

final class VegetationDecoration
{
    private static final Map<BiomeSource, List<FeatureSorter.StepFeatureData>> FEATURES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<BiomeSource, java.util.Optional<VegetationOrder>> SOURCE_ORDER = Collections.synchronizedMap(new WeakHashMap<>());

    static void apply(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, TFCChunkGenerator generator)
    {
        final ChunkPos chunkPos = chunk.getPos();
        final SectionPos section = SectionPos.of(chunkPos, level.getMinSectionY());
        final BlockPos origin = section.origin();
        final BiomeSource source = generator.getBiomeSource();
        final List<FeatureSorter.StepFeatureData> ordered;
        synchronized (FEATURES)
        {
            ordered = FEATURES.computeIfAbsent(source, key -> FeatureSorter.buildFeaturesPerStep(
                List.copyOf(key.possibleBiomes()), biome -> biome.value().getGenerationSettings().features(), true));
        }
        final VegetationOrder sourceOrder;
        synchronized (SOURCE_ORDER)
        {
            sourceOrder = SOURCE_ORDER.computeIfAbsent(source, key -> java.util.Optional.ofNullable(VegetationOrder.create(key))).orElse(null);
        }
        final Map<Integer, List<Structure>> structuresByStep = level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
            .stream().collect(Collectors.groupingBy(structure -> structure.step().ordinal()));
        final Set<Holder<Biome>> adjacent = new ObjectArraySet<>();
        ChunkPos.rangeClosed(chunkPos, 1).forEach(pos -> {
            final ChunkAccess neighbor = level.getChunk(pos.x(), pos.z());
            final LevelChunkSection[] sections = neighbor.getSections();
            final NoiseBiomeChunk noise = neighbor instanceof ProtoChunk proto ? proto.getNoiseBiomeChunk() : null;
            for (int i = 0; i < sections.length; i++)
                collectSectionBiomes(sections[i], noise == null ? null : noise.getSection(neighbor.getMinSectionY() + i), adjacent);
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
                if (sourceOrder != null)
                {
                    final TreeMap<Integer, PlacedFeature> sourceFeatures = new TreeMap<>();
                    final TreeMap<Integer, PlacedFeature> fallback = new TreeMap<>();
                    PlacedFeature geology = null;
                    for (Holder<Biome> biome : adjacent)
                    {
                        final var byStep = biome.value().getGenerationSettings().features();
                        if (step >= byStep.size()) continue;
                        for (Holder<PlacedFeature> holder : byStep.get(step))
                        {
                            final String name = holder.unwrapKey().map(key -> key.identifier().toString()).orElse("");
                            if (name.equals("tfc:geology")) { geology = holder.value(); continue; }
                            final int index = sourceOrder.index(step, holder);
                            if (index >= 0) sourceFeatures.putIfAbsent(index, holder.value());
                            else fallback.putIfAbsent(order.indexMapping().applyAsInt(holder.value()), holder.value());
                        }
                    }
                    if (geology != null) { seed(random, base, 0, step); placer.placeWithBiomeCheck(geology, random, origin); }
                    for (var entry : sourceFeatures.entrySet())
                    { seed(random, base, entry.getKey(), step); placer.placeWithBiomeCheck(entry.getValue(), random, origin); }
                    for (var entry : fallback.entrySet())
                    { seed(random, base, entry.getKey(), step); placer.placeWithBiomeCheck(entry.getValue(), random, origin); }
                    continue;
                }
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

    static void collectSectionBiomes(LevelChunkSection section, PalettedContainerRO<Holder<Biome>> noise,
        Set<Holder<Biome>> result)
    {
        if (noise != null)
        {
            noise.getAll(result::add);
            return;
        }
        // Full chunks retain block-resolution biomes, not their original quart palette.
        for (int y = 2; y < 16; y += 4)
            for (int z = 2; z < 16; z += 4)
                for (int x = 2; x < 16; x += 4)
                    result.add(section.getBiome(x, y, z));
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
