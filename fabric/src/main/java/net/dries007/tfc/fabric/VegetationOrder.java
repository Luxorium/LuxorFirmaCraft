/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/** Source-order metadata used only to recover decorator indices, never to place absent features. */
final class VegetationOrder
{
    private final Map<String, String> aliases;
    private final List<Map<String, Integer>> indices;

    private VegetationOrder(Map<String, String> aliases, List<Map<String, Integer>> indices)
    { this.aliases = aliases; this.indices = indices; }

    static VegetationOrder create(BiomeSource source)
    {
        final JsonObject metadata = Geology.template("feature_order");
        final JsonObject biomes = metadata.getAsJsonObject("biomes");
        final Map<String, String> aliases = new HashMap<>();
        metadata.getAsJsonObject("aliases").entrySet().forEach(entry -> aliases.put(entry.getKey(), entry.getValue().getAsString()));
        final Map<String, PlacedFeature> virtual = new HashMap<>();
        final Map<PlacedFeature, String> names = new IdentityHashMap<>();
        final List<List<HolderSet<PlacedFeature>>> schedules = new ArrayList<>();
        for (var biome : source.possibleBiomes())
        {
            final String name = biome.unwrapKey().map(key -> key.identifier().toString()).orElse("");
            if (!biomes.has(name)) return null; // A custom biome needs its actual data-pack order.
            final List<HolderSet<PlacedFeature>> schedule = new ArrayList<>();
            for (var value : biomes.getAsJsonArray(name))
            {
                final List<Holder<PlacedFeature>> step = new ArrayList<>();
                for (var feature : value.getAsJsonArray())
                {
                    final String id = feature.getAsString();
                    final PlacedFeature placed = virtual.computeIfAbsent(id, key -> {
                        final PlacedFeature created = new PlacedFeature(Holder.direct(new VirtualFeature()), List.of());
                        names.put(created, key);
                        return created;
                    });
                    step.add(Holder.direct(placed));
                }
                schedule.add(HolderSet.direct(step));
            }
            schedules.add(schedule);
        }
        final List<FeatureSorter.StepFeatureData> ordered = FeatureSorter.buildFeaturesPerStep(schedules, value -> value, true);
        final List<Map<String, Integer>> indices = new ArrayList<>();
        for (var step : ordered)
        {
            final Map<String, Integer> byName = new HashMap<>();
            for (int i = 0; i < step.features().size(); i++) byName.put(names.get(step.features().get(i)), i);
            indices.add(byName);
        }
        return new VegetationOrder(aliases, indices);
    }

    int index(int step, Holder<PlacedFeature> feature)
    {
        if (step >= indices.size()) return -1;
        final String alias = feature.unwrapKey().map(key -> key.identifier().toString()).orElse("");
        final String original = aliases.get(alias);
        return original == null ? -1 : indices.get(step).getOrDefault(original, -1);
    }

    // Identity-only graph node; it is never registered, serialized, or executed.
    private static final class VirtualFeature implements Feature
    {
        @Override public MapCodec<? extends Feature> codec() { throw new UnsupportedOperationException(); }
        @Override public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos)
        { throw new UnsupportedOperationException(); }
    }
}
