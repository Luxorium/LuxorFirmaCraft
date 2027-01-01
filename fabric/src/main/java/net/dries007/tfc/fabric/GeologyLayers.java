/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.util.RandomSource;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

import net.dries007.tfc.fabric.world.layer.framework.Area;
import net.dries007.tfc.fabric.world.region.ChooseRocks;

final class GeologyLayers
{
    private static final int[] OFFSETS = new int[16];

    static
    {
        final RandomSource random = new XoroshiroRandomSource(1923874192341L);
        for (int i = 0; i < OFFSETS.length; i++) OFFSETS[i] = random.nextInt(100_000);
    }

    record Rock(String id, BlockState raw, BlockState hardened, BlockState gravel, BlockState loose, BlockState mossy,
                BlockState cobble, BlockState sand, BlockState sandstone, boolean karst, boolean mafic)
    {
        Rock(String name)
        {
            this(name, Geology.template("rock_settings/" + name));
        }

        private Rock(String name, JsonObject spec)
        {
            this(name, state(Identifier.parse(spec.get("raw").getAsString())), state(Identifier.parse(spec.get("hardened").getAsString())),
                state(Identifier.parse(spec.get("gravel").getAsString())), state(Identifier.parse(spec.get("loose").getAsString())),
                state(Identifier.parse(spec.get("mossy_loose").getAsString())), state(Identifier.parse(spec.get("cobble").getAsString())),
                state(Identifier.parse(spec.get("sand").getAsString())),
                state(Identifier.parse(spec.get("sandstone").getAsString())), spec.has("karst") && spec.get("karst").getAsBoolean(),
                spec.has("mafic") && spec.get("mafic").getAsBoolean());
        }
    }

    private record Layer(Rock rock, List<Layer> next) {}

    private final Map<Block, Rock> rocks = new IdentityHashMap<>();
    private final Map<Block, Rock> hostRocks = new IdentityHashMap<>();
    private final Map<Block, BlockState> hardened = new IdentityHashMap<>();
    private final List<List<Layer>> groups;
    private final ThreadLocal<Sampler> samplers = ThreadLocal.withInitial(Sampler::new);

    GeologyLayers()
    {
        final JsonObject settings = GeologyRegion.SETTINGS.getAsJsonObject("rock_layer_settings");
        final Map<String, Rock> byName = new HashMap<>();
        for (String name : settings.getAsJsonObject("rocks").keySet())
        {
            final JsonObject spec = Geology.template("rock_settings/" + name);
            final Rock rock = new Rock(name, spec);
            byName.put(name, rock);
            index(rock, spec.has("spike") ? optionalState(Identifier.parse(spec.get("spike").getAsString())) : null);
        }

        final Map<String, List<Layer>> layers = new HashMap<>();
        final List<Layer> bottom = new ArrayList<>();
        layers.put("bottom", bottom);
        for (JsonElement id : settings.getAsJsonArray("bottom"))
        {
            bottom.add(new Layer(byName.get(id.getAsString()), bottom));
        }
        for (JsonElement definition : settings.getAsJsonArray("layers"))
        {
            final JsonObject entry = definition.getAsJsonObject();
            final List<Layer> choices = new ArrayList<>();
            entry.getAsJsonObject("layers").entrySet().forEach(pair ->
                choices.add(new Layer(byName.get(pair.getKey()), layers.get(pair.getValue().getAsString()))));
            layers.put(entry.get("id").getAsString(), choices);
        }
        for (String group : List.of("land", "ocean_floor", "volcanic", "uplift"))
        {
            final List<Layer> choices = new ArrayList<>();
            for (JsonElement id : settings.getAsJsonArray(group))
            {
                choices.addAll(layers.get(id.getAsString()));
            }
            layers.put(group, choices);
        }
        // Indexed by the low two bits set in ChooseRocks.
        groups = List.of(layers.get("ocean_floor"), layers.get("volcanic"), layers.get("land"), layers.get("uplift"));
    }

    GeologyLayers(GeologySettings.Layers data)
    {
        final Map<String, Rock> byName = new HashMap<>();
        data.rocks().forEach((name, holder) -> {
            final GeologySettings.Rock spec = holder.value();
            final Rock rock = new Rock(name, state(spec.raw()), state(spec.hardened()), state(spec.gravel()),
                spec.loose().map(GeologyLayers::state).orElse(null),
                spec.mossyLoose().map(GeologyLayers::state).orElse(null),
                state(spec.cobble()), state(spec.sand()), state(spec.sandstone()), spec.karst().orElse(false), spec.mafic().orElse(false));
            byName.put(name, rock);
            index(rock, spec.spike().map(GeologyLayers::state).orElse(null));
        });
        final Map<String, List<Layer>> baked = new HashMap<>();
        final List<Layer> bottom = new ArrayList<>();
        baked.put("bottom", bottom);
        for (String id : data.bottom()) bottom.add(new Layer(byName.get(id), bottom));
        for (GeologySettings.Layer layer : data.layers())
        {
            final List<Layer> choices = new ArrayList<>();
            layer.layers().forEach((rock, next) -> choices.add(new Layer(byName.get(rock), baked.get(next))));
            baked.put(layer.id(), choices);
        }
        groups = List.of(group(baked, data.oceanFloor()), group(baked, data.volcanic()),
            group(baked, data.land()), group(baked, data.uplift()));
    }

    private static List<Layer> group(Map<String, List<Layer>> layers, List<String> ids)
    {
        final List<Layer> result = new ArrayList<>();
        for (String id : ids) result.addAll(layers.get(id));
        return result;
    }

    private void index(Rock rock, BlockState spike)
    {
        for (BlockState state : new BlockState[] {rock.raw(), rock.hardened(), rock.gravel()})
            hostRocks.put(state.getBlock(), rock);
        for (BlockState state : new BlockState[] {rock.raw(), rock.hardened(), rock.gravel(), rock.cobble(),
            rock.sand(), rock.sandstone(), rock.loose(), rock.mossy(), spike})
            if (state != null) rocks.put(state.getBlock(), rock);
        hardened.put(rock.raw().getBlock(), rock.hardened());
    }

    private static BlockState state(Identifier id)
    {
        return BuiltInRegistries.BLOCK.getOptional(id)
            .orElseThrow(() -> new IllegalArgumentException("Unknown rock block: " + id)).defaultBlockState();
    }

    private static BlockState optionalState(Identifier id)
    {
        return BuiltInRegistries.BLOCK.getOptional(id).map(Block::defaultBlockState).orElse(null);
    }

    Rock sampleAtLayer(int point, int depth)
    {
        return samplers.get().sample(groups, point, depth);
    }

    boolean isKarst(int point)
    {
        return sampleAtLayer(point, 0).karst();
    }

    Rock rock(Block block)
    {
        return rocks.get(block);
    }

    Rock hostRock(Block block) { return hostRocks.get(block); }
    BlockState hardened(Block block) { return hardened.get(block); }

    // A region point and depth always yield the same sample. Reuse across columns
    // without sharing mutable Xoroshiro state between world generation workers.
    private static final class Sampler
    {
        private final RandomSource random = new XoroshiroRandomSource(0);
        private final Rock[] cache = new Rock[256];
        private final long[] keys = new long[256];
        private Rock[] column = new Rock[384];

        Rock sample(List<List<Layer>> groups, int point, int depth)
        {
            final long key = ((long) point << 32) | depth;
            final int index = (point * 31 + depth) & 255;
            if (cache[index] != null && keys[index] == key) return cache[index];

            random.setSeed(point >> ChooseRocks.TYPE_BITS);
            final List<Layer> choices = groups.get(point & ChooseRocks.TYPE_MASK);
            Layer layer = choices.get(random.nextInt(choices.size()));
            for (int i = 0; i < depth; i++)
            {
                layer = layer.next.get(random.nextInt(layer.next.size()));
            }
            keys[index] = key;
            return cache[index] = layer.rock;
        }
    }

    // The caller consumes a column before the next sample on this worker.
    Rock[] column(GeologyRegion region, int x, int z, int top, int minY, int maxY)
    {
        final Sampler sampler = samplers.get();
        if (sampler.column.length < maxY - minY + 1) sampler.column = new Rock[maxY - minY + 1];
        final Area cells = region.rocks.get();
        float layerTop = top > 125 ? 125 + 0.3f * (top - 125) : top;
        int y = maxY;
        for (int depth = 0; y >= minY; depth++)
        {
            final int offset = (depth & 7) * 2;
            final int u = x + OFFSETS[offset], v = z + OFFSETS[offset + 1];
            final float bottom = layerTop - (float) region.height.noise(u, v);
            final float sx = (float) region.skewX.noise(u, v), sz = (float) region.skewZ.noise(u, v);
            int lastSeed = 0;
            Rock rock = null;
            for (; y >= bottom && y >= minY; y--)
            {
                final float delta = layerTop - y + 12;
                final int seed = cells.get(x + (int) (sx * delta), z + (int) (sz * delta));
                if (rock == null || seed != lastSeed)
                {
                    rock = sampler.sample(groups, seed, depth);
                    lastSeed = seed;
                }
                sampler.column[y - minY] = rock;
            }
            layerTop = bottom;
        }
        return sampler.column;
    }

    /** The same layer calculation used by column(), with the values exposed for F3. */
    void debug(GeologyRegion region, int x, int y, int z, int top, java.util.function.BiConsumer<String, String> info)
    {
        float layerTop = top > 125 ? 125 + 0.3f * (top - 125) : top;
        int depth = 0;
        float height;
        int u, v;
        do
        {
            final int offset = (depth & 7) * 2;
            u = x + OFFSETS[offset];
            v = z + OFFSETS[offset + 1];
            height = (float) region.height.noise(u, v);
            if (layerTop - y <= height) break;
            layerTop -= height;
            depth++;
        } while (true);
        final float sx = (float) region.skewX.noise(u, v), sz = (float) region.skewZ.noise(u, v);
        final float delta = layerTop - y;
        final int skewX = x + (int) (sx * (delta + 12)), skewZ = z + (int) (sz * (delta + 12));
        final int point = region.rocks.get().get(skewX, skewZ);
        final Rock rock = samplers.get().sample(groups, point, depth);
        info.accept("TFC terrain", "Surface: %d dY: %.1f Layer: %d Height: %.1f".formatted(top, delta, depth, height));
        info.accept("TFC rock sample", "Offset: %d, %d Skew: %.1f, %.1f / %d, %d Seed: %d Type: %d".formatted(
            u, v, sx, sz, skewX, skewZ, point >> ChooseRocks.TYPE_BITS, point & ChooseRocks.TYPE_MASK));
        info.accept("TFC rock", BuiltInRegistries.BLOCK.getKey(rock.raw().getBlock()).toString());
    }

    Rock[] surface(GeologyRegion region, ChunkAccess chunk, int startX, int startZ)
    {
        final Rock[] result = new Rock[256];
        for (int x = startX; x < startX + 16; x++)
        {
            for (int z = startZ; z < startZ + 16; z++)
            {
                final int top = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                if (top >= chunk.getMinY()) result[(x & 15) * 16 + (z & 15)] = column(region, x, z, 0, 0, 0)[0];
            }
        }
        return result;
    }
}
