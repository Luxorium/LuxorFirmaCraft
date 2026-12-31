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
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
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

    record Rock(String id, BlockState raw, BlockState hardened, BlockState gravel, BlockState loose, BlockState mossy, boolean karst)
    {
        Rock(String name)
        {
            this(name, LFC.block("rock/raw/" + name).defaultBlockState(), LFC.block("rock/hardened/" + name).defaultBlockState(),
                LFC.block("rock/gravel/" + name).defaultBlockState(), LFC.block("rock/loose/" + name).defaultBlockState(), LFC.block("rock/mossy_loose/" + name).defaultBlockState(),
                Geology.template("rock_settings/" + name).get("karst").getAsBoolean());
        }
    }

    private record Layer(Rock rock, List<Layer> next) {}

    private final Rock tuff;
    private final Map<Block, Rock> rocks = new IdentityHashMap<>();
    private final List<List<Layer>> groups;
    private final ThreadLocal<Sampler> samplers = ThreadLocal.withInitial(Sampler::new);

    GeologyLayers()
    {
        final JsonObject settings = GeologyRegion.SETTINGS.getAsJsonObject("rock_layer_settings");
        final Map<String, Rock> byName = new HashMap<>();
        for (String name : settings.getAsJsonObject("rocks").keySet())
        {
            final Rock rock = new Rock(name);
            byName.put(name, rock);
            rocks.put(rock.raw.getBlock(), rock);
            rocks.put(rock.hardened.getBlock(), rock);
            rocks.put(rock.gravel.getBlock(), rock);
        }

        tuff = byName.get("tuff");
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

    boolean isKarst(int point)
    {
        return samplers.get().sample(groups, point, 0).karst();
    }

    Rock rock(Block block)
    {
        return rocks.get(block);
    }

    // A region point and depth always yield the same sample. Reuse across columns
    // without sharing mutable Xoroshiro state between world generation workers.
    private static final class Sampler
    {
        private final RandomSource random = new XoroshiroRandomSource(0);
        private final Rock[] cache = new Rock[256];
        private final long[] keys = new long[256];
        private final Rock[] surface = new Rock[256];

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

    Rock[] generate(GeologyRegion region, ChunkAccess chunk, int startX, int startZ)
    {
        final Sampler sampler = samplers.get();
        final Area cells = region.rocks.get();
        final int minY = chunk.getMinY();
        final Rock[] surface = sampler.surface;
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int x = startX; x < startX + 16; x++)
        {
            for (int z = startZ; z < startZ + 16; z++)
            {
                final int top = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
                final int index = (x - startX) * 16 + z - startZ;
                surface[index] = null;
                final int regionRock = cells.get(x, z);
                final int tuffDepth = (regionRock & ChooseRocks.TYPE_MASK) == ChooseRocks.VOLCANIC
                    ? Math.clamp(Math.round(((float) region.tuff.noise(x, z) - 0.1f) * 60), 0, 20) : 0;
                float layerTop = top > 125 ? 125 + 0.3f * (top - 125) : top;
                int y = top;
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
                        cursor.set(x, y, z);
                        final Block block = chunk.getBlockState(cursor).getBlock();
                        final boolean stone = block == Blocks.STONE || block == Blocks.DEEPSLATE || block == Blocks.GRANITE
                            || block == Blocks.ANDESITE || block == Blocks.DIORITE || block == Blocks.TUFF;
                        if (!stone && block != Blocks.GRAVEL && y != top) continue;

                        final float delta = layerTop - y + 12;
                        final int seed = cells.get(x + (int) (sx * delta), z + (int) (sz * delta));
                        if (rock == null || seed != lastSeed)
                        {
                            rock = sampler.sample(groups, seed, depth);
                            lastSeed = seed;
                        }
                        final Rock host = top - y < tuffDepth ? tuff : rock;
                        if (y == top) surface[index] = host;
                        if (block == Blocks.GRAVEL) chunk.setBlockState(cursor, host.gravel);
                        else if (stone)
                        {
                            final boolean exposedBelow = y > minY && chunk.getBlockState(cursor.setY(y - 1)).isAir();
                            chunk.setBlockState(cursor.setY(y), exposedBelow ? host.hardened : host.raw);
                        }
                    }
                    layerTop = bottom;
                }
            }
        }
        return surface;
    }
}
