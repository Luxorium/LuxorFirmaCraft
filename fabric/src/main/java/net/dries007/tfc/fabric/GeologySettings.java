/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import com.mojang.datafixers.util.Either;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.codec.RegistryFileCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/** Per-generator world settings, using the upstream preset and rock registry schema. */
record GeologySettings(boolean flatBedrock, int spawnDistance, int spawnCenterX, int spawnCenterZ,
    int temperatureScale, float temperatureConstant, int rainfallScale, float rainfallConstant,
    Layers rockLayerSettings, float continentalness, float grassDensity, boolean finiteContinents)
{
    static final ResourceKey<Registry<Rock>> ROCK_KEY = Rock.KEY;
    static final Codec<GeologySettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        Codec.BOOL.fieldOf("flat_bedrock").forGetter(GeologySettings::flatBedrock),
        Codec.INT.fieldOf("spawn_distance").forGetter(GeologySettings::spawnDistance),
        Codec.INT.fieldOf("spawn_center_x").forGetter(GeologySettings::spawnCenterX),
        Codec.INT.fieldOf("spawn_center_z").forGetter(GeologySettings::spawnCenterZ),
        Codec.INT.fieldOf("temperature_scale").forGetter(GeologySettings::temperatureScale),
        Codec.FLOAT.optionalFieldOf("temperature_constant", 0f).forGetter(GeologySettings::temperatureConstant),
        Codec.INT.fieldOf("rainfall_scale").forGetter(GeologySettings::rainfallScale),
        Codec.FLOAT.optionalFieldOf("rainfall_constant", 0f).forGetter(GeologySettings::rainfallConstant),
        Layers.CODEC.fieldOf("rock_layer_settings").forGetter(GeologySettings::rockLayerSettings),
        Codec.FLOAT.fieldOf("continentalness").forGetter(GeologySettings::continentalness),
        Codec.FLOAT.fieldOf("grass_density").forGetter(GeologySettings::grassDensity),
        Codec.BOOL.fieldOf("finite_continents").forGetter(GeologySettings::finiteContinents)
    ).apply(instance, GeologySettings::new));


    record Rock(Identifier raw, Identifier hardened, Identifier gravel, Identifier cobble, Identifier sand, Identifier sandstone,
        Optional<Identifier> spike, Optional<Identifier> loose, Optional<Identifier> mossyLoose, Optional<Boolean> karst, Optional<Boolean> mafic)
    {
        static final ResourceKey<Registry<Rock>> KEY = ResourceKey.createRegistryKey(LFC.id("worldgen/rock_settings"));
        private static final Codec<Identifier> BLOCK = Identifier.CODEC.validate(id ->
            BuiltInRegistries.BLOCK.containsKey(id) ? DataResult.success(id) : DataResult.error(() -> "Unknown rock block: " + id));
        static final Codec<Rock> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            BLOCK.fieldOf("raw").forGetter(Rock::raw),
            BLOCK.fieldOf("hardened").forGetter(Rock::hardened),
            BLOCK.fieldOf("gravel").forGetter(Rock::gravel),
            BLOCK.fieldOf("cobble").forGetter(Rock::cobble),
            BLOCK.fieldOf("sand").forGetter(Rock::sand),
            BLOCK.fieldOf("sandstone").forGetter(Rock::sandstone),
            BLOCK.optionalFieldOf("spike").forGetter(Rock::spike),
            BLOCK.optionalFieldOf("loose").forGetter(Rock::loose),
            BLOCK.optionalFieldOf("mossy_loose").forGetter(Rock::mossyLoose),
            Codec.BOOL.optionalFieldOf("karst").forGetter(Rock::karst),
            Codec.BOOL.optionalFieldOf("mafic").forGetter(Rock::mafic)
        ).apply(instance, Rock::new));
    }

    record Layer(String id, Map<String, String> layers)
    {
        // NBT compounds do not preserve order. Encode as pairs so layer selection stays stable across saves.
        private static final Codec<Pair<String, String>> PAIR = Codec.mapPair(
            Codec.STRING.fieldOf("key"), Codec.STRING.fieldOf("value")).codec();
        private static final Codec<Map<String, String>> ORDERED = Codec.either(
            Codec.unboundedMap(Codec.STRING, Codec.STRING), PAIR.listOf()).flatXmap(e -> e.map(
                map -> DataResult.success(new LinkedHashMap<>(map)), pairs -> {
                    final Map<String, String> map = new LinkedHashMap<>();
                    for (Pair<String, String> pair : pairs)
                        if (map.putIfAbsent(pair.getFirst(), pair.getSecond()) != null)
                            return DataResult.error(() -> "Duplicate rock in layer: " + pair.getFirst());
                    return DataResult.success(map);
                }), map -> DataResult.success(Either.right(map.entrySet().stream()
                    .map(e -> Pair.of(e.getKey(), e.getValue())).toList())));
        static final Codec<Layer> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("id").forGetter(Layer::id), ORDERED.fieldOf("layers").forGetter(Layer::layers)
        ).apply(instance, Layer::new));
    }

    record Layers(Map<String, Holder<Rock>> rocks, List<String> bottom, List<Layer> layers,
        List<String> oceanFloor, List<String> land, List<String> volcanic, List<String> uplift)
    {
        private static final Codec<Layers> RAW_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.unboundedMap(Codec.STRING, RegistryFileCodec.create(Rock.KEY, Rock.CODEC, true)).fieldOf("rocks").forGetter(Layers::rocks),
            Codec.STRING.listOf().fieldOf("bottom").forGetter(Layers::bottom),
            Layer.CODEC.listOf().fieldOf("layers").forGetter(Layers::layers),
            Codec.STRING.listOf().fieldOf("ocean_floor").forGetter(Layers::oceanFloor),
            Codec.STRING.listOf().fieldOf("land").forGetter(Layers::land),
            Codec.STRING.listOf().fieldOf("volcanic").forGetter(Layers::volcanic),
            Codec.STRING.listOf().fieldOf("uplift").forGetter(Layers::uplift)
        ).apply(instance, Layers::new));
        static final Codec<Layers> CODEC = RAW_CODEC.comapFlatMap(Layers::validate, layers -> layers);

        private static DataResult<Layers> validate(Layers data)
        {
            for (String rock : data.bottom)
                if (!data.rocks.containsKey(rock)) return DataResult.error(() -> "No rock with id: " + rock);
            final Set<String> seen = new HashSet<>();
            final Map<String, Integer> sizes = new HashMap<>();
            final Map<String, Boolean> safe = new HashMap<>();
            seen.add("bottom");
            sizes.put("bottom", data.bottom.size());
            safe.put("bottom", !data.bottom.isEmpty());
            for (Layer layer : data.layers)
            {
                if (seen.contains(layer.id)) return DataResult.error(() -> "Duplicate layer: " + layer.id);
                boolean usable = !layer.layers.isEmpty();
                for (var entry : layer.layers.entrySet())
                {
                    if (!data.rocks.containsKey(entry.getKey())) return DataResult.error(() -> "No rock with id: " + entry.getKey());
                    if (!seen.contains(entry.getValue())) return DataResult.error(() -> "No earlier layer with id: " + entry.getValue());
                    usable &= safe.get(entry.getValue());
                }
                seen.add(layer.id);
                sizes.put(layer.id, layer.layers.size());
                safe.put(layer.id, usable);
            }
            for (List<String> group : List.of(data.oceanFloor, data.land, data.volcanic, data.uplift))
            {
                int choices = 0;
                for (String id : group)
                {
                    if (!seen.contains(id)) return DataResult.error(() -> "No layer with id: " + id);
                    if (sizes.get(id) > 0 && !safe.get(id)) return DataResult.error(() -> "Layer has an empty downstream choice: " + id);
                    choices += sizes.get(id);
                }
                if (choices == 0) return DataResult.error(() -> "Rock layer group has no choices");
            }
            return DataResult.success(data);
        }
    }
}
