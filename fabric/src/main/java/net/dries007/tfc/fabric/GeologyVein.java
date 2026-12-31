/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReferenceArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.material.Fluids;

import net.dries007.tfc.fabric.world.noise.Metaballs2D;
import net.dries007.tfc.fabric.world.noise.Metaballs3D;
import net.dries007.tfc.fabric.world.noise.Noise3D;
import net.dries007.tfc.fabric.world.noise.OpenSimplex3D;

/** VeinFeature's per-origin random streams, evaluated only within the current chunk. */
final class GeologyVein
{
    private static final Noise3D EDGE = new OpenSimplex3D(15189385L).octaves(2).scaled(0, -9);
    private static final TagKey<Block> GRASS = TagKey.create(Registries.BLOCK, LFC.id("grass"));
    private static final TagKey<Block> KAOLIN_REPLACEABLE = TagKey.create(Registries.BLOCK, LFC.id("kaolin_clay_replaceable"));
    private static final TagKey<Block> REPLACEABLE = TagKey.create(Registries.BLOCK, LFC.id("single_block_replaceable"));

    private enum Shape { CLUSTER, DISC, PIPE, KAOLIN }

    private final Map<Block, Target> targets = new IdentityHashMap<>();
    private final List<TaggedTarget> tagTargets = new ArrayList<>();
    private final AtomicReferenceArray<Origin> origins = new AtomicReferenceArray<>(256);
    private final Shape shape;
    private final long salt;
    private final int rarity, minY, maxY, size, height;
    private final float density;
    private final boolean project, offset, nearLava;
    private final Indicator indicator;
    private final PipeSettings pipe;

    GeologyVein(String template)
    {
        this(Geology.template("vein/" + checkedName(template)));
    }

    private static String checkedName(String name)
    {
        if (!name.matches("[a-z0-9_]+")) throw new IllegalArgumentException("Invalid vein name " + name);
        return name;
    }

    GeologyVein(JsonObject spec)
    {
        final JsonObject config = spec.getAsJsonObject("config");
        shape = switch (spec.get("type").getAsString())
        {
            case "tfc:cluster_vein" -> Shape.CLUSTER;
            case "tfc:disc_vein" -> Shape.DISC;
            case "tfc:pipe_vein" -> Shape.PIPE;
            case "tfc:kaolin_disc_vein" -> Shape.KAOLIN;
            default -> throw new IllegalArgumentException("Unknown vein type " + spec.get("type"));
        };
        final JsonElement name = config.get("random_name");
        if (name.getAsJsonPrimitive().isNumber()) salt = name.getAsLong();
        else
        {
            final RandomSupport.Seed128bit seed = RandomSupport.seedFromHashOf(name.getAsString());
            salt = seed.seedLo() ^ seed.seedHi();
        }
        rarity = config.get("rarity").getAsInt();
        density = config.get("density").getAsFloat();
        minY = config.get("min_y").getAsInt();
        maxY = config.get("max_y").getAsInt();
        size = config.get(shape == Shape.PIPE ? "radius" : "size").getAsInt();
        height = shape == Shape.CLUSTER ? size : config.get("height").getAsInt();
        project = config.has("project") && config.get("project").getAsBoolean();
        offset = config.has("project_offset") && config.get("project_offset").getAsBoolean();
        nearLava = config.has("near_lava") && config.get("near_lava").getAsBoolean();
        indicator = config.has("indicator") ? new Indicator(config.getAsJsonObject("indicator")) : null;
        pipe = shape == Shape.PIPE ? new PipeSettings(config) : null;

        int index = 0;
        for (JsonElement entry : config.getAsJsonArray("blocks"))
        {
            final JsonObject rule = entry.getAsJsonObject();
            final WeightedStates weighted = new WeightedStates(rule.getAsJsonArray("with"));
            for (JsonElement host : rule.getAsJsonArray("replace"))
            {
                final String id = host.getAsString();
                if (id.startsWith("#")) tagTargets.add(new TaggedTarget(index, TagKey.create(Registries.BLOCK, Identifier.parse(id.substring(1))), weighted));
                else targets.put(block(host), new Target(index, weighted));
            }
            index++;
        }
    }

    private static Block block(JsonElement id)
    {
        final Identifier key = Identifier.parse(id.getAsString());
        return BuiltInRegistries.BLOCK.getOptional(key).orElseThrow(() -> new IllegalArgumentException("Unknown vein block " + key));
    }

    static BlockState blockState(JsonElement value)
    {
        if (value.isJsonPrimitive()) return block(value).defaultBlockState();
        final JsonObject normalized = value.getAsJsonObject().deepCopy();
        if (normalized.has("Name")) normalized.add("id", normalized.remove("Name"));
        if (normalized.has("Properties")) normalized.add("properties", normalized.remove("Properties"));
        return BlockState.CODEC.parse(JsonOps.INSTANCE, normalized).getOrThrow();
    }

    private record Target(int index, WeightedStates states) {}
    private record TaggedTarget(int index, TagKey<Block> tag, WeightedStates states) {}

    private WeightedStates target(BlockState state)
    {
        final Target direct = targets.get(state.getBlock());
        int index = direct == null ? -1 : direct.index;
        WeightedStates selected = direct == null ? null : direct.states;
        for (TaggedTarget tagged : tagTargets)
            if (tagged.index > index && state.is(tagged.tag)) { index = tagged.index; selected = tagged.states; }
        return selected;
    }

    // A vein origin (including the very common empty result) is reused across
    // neighboring chunks. Keep only immutable, seed-keyed data across workers.
    private record Origin(long seed, int cx, int cz, int x, int y, int z, int dx, int dz, int radius, ShapeSampler sampler) {}

    private Origin origin(long seed, int cx, int cz)
    {
        final int index = (cx & 15) | ((cz & 15) << 4);
        Origin entry = origins.get(index);
        if (entry == null || entry.seed != seed || entry.cx != cx || entry.cz != cz)
        {
            entry = sampleOrigin(seed, cx, cz);
            origins.set(index, entry);
        }
        return entry;
    }

    private Origin sampleOrigin(long seed, int cx, int cz)
    {
        final RandomSource origin = new XoroshiroRandomSource(seed ^ cx * 61728364132L, salt ^ cz * 16298364123L);
        if (origin.nextInt(rarity) != 0) return new Origin(seed, cx, cz, 0, 0, 0, 0, 0, 0, null);
        final float angle = pipe == null ? 0 : origin.nextFloat() * Mth.TWO_PI;
        final int ox = (cx << 4) + origin.nextInt(16);
        final int margin = pipe == null ? size : height;
        final int range = maxY - minY - 2 * margin;
        final int oy = range > 0 ? minY + margin + origin.nextInt(range) : (minY + maxY) / 2;
        final int oz = (cz << 4) + origin.nextInt(16);
        final ShapeSampler sampler = switch (shape)
        {
            case CLUSTER -> new Cluster(Metaballs3D.simple(origin, size));
            case PIPE -> pipe.create(origin, angle);
            case DISC, KAOLIN -> new Disc(Metaballs2D.simple(origin, size));
        };
        final int dx, dz;
        if (offset)
        {
            final int hash = (int) ((182739412341L ^ ox * 501125321L ^ oy * 1136930381L ^ oz) * 0x27d4eb2d);
            final RandomSource shift = new XoroshiroRandomSource(hash);
            dx = shift.nextInt(16) - shift.nextInt(16);
            dz = shift.nextInt(16) - shift.nextInt(16);
        }
        else dx = dz = 0;
        return new Origin(seed, cx, cz, ox, oy, oz, dx, dz, size + sampler.skew(), sampler);
    }

    void generate(WorldGenLevel level, ChunkAccess chunk, RandomSource random, int startX, int startZ)
    {
        if (shape == Shape.KAOLIN && (Geology.climateAt(level, startX, startZ).temperature() < 18f
            || Geology.averageGroundwater(level, startX, startZ) < 300f)) return;
        generatePlaced(level, chunk, random, startX, startZ);
    }

    // Climate and other placement modifiers have already run for a placed pass.
    void generatePlaced(WorldGenLevel level, ChunkAccess chunk, RandomSource random, int startX, int startZ)
    {
        final long seed = level.getSeed();
        final int reach = 1 + (size >> 4);
        final int cx = startX >> 4, cz = startZ >> 4;
        for (int x = cx - reach; x <= cx + reach; x++)
        {
            for (int z = cz - reach; z <= cz + reach; z++)
            {
                final Origin entry = origin(seed, x, z);
                if (entry.sampler == null || entry.x + entry.radius < startX || entry.z + entry.radius < startZ
                    || entry.x - entry.radius > startX + 15 || entry.z - entry.radius > startZ + 15) continue;
                place(level, chunk, random, entry, startX, startZ);
            }
        }
    }

    private void place(WorldGenLevel level, ChunkAccess chunk, RandomSource random, Origin entry, int startX, int startZ)
    {
        final int ox = entry.x, oy = entry.y, oz = entry.z, radius = entry.radius;
        final ShapeSampler sampler = entry.sampler;
        final int low = Math.max(minY, oy - height), high = Math.min(maxY, oy + height);
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = Math.max(startX, ox - radius); x <= Math.min(startX + 15, ox + radius); x++)
        {
            for (int z = Math.max(startZ, oz - radius); z <= Math.min(startZ + 15, oz + radius); z++)
            {
                final int surface = project ? level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x + entry.dx, z + entry.dz) : 0;
                if (nearLava && !hasLava(level, cursor, x, z)) continue;
                // A disc's horizontal profile is constant for the entire column.
                final float edge = sampler instanceof Disc disc ? disc.edge(x - ox, z - oz) : 1f;
                int highest = Integer.MIN_VALUE;
                for (int y = low; y <= high; y++)
                {
                    final float threshold = random.nextFloat();
                    final float chance = switch (sampler)
                    {
                        case Cluster cluster -> cluster.balls.inside(x - ox, y - oy, z - oz) ? density : 0f;
                        case Pipe pipe -> pipe.inside(x - ox, y - oy, z - oz, size, height) ? density : 0f;
                        case Disc ignored -> shape == Shape.KAOLIN ? density * edge : density
                            * Mth.clampedMap(Math.abs(y - oy), 0.7f * height, height, 1f, 0.4f) * edge;
                    };
                    if (threshold >= chance || !level.isInsideBuildHeight(y + surface)) continue;
                    cursor.set(x, y + surface, z);
                    final BlockState hostState = chunk.getBlockState(cursor);
                    final BlockState ore;
                    if (shape == Shape.KAOLIN)
                    {
                        if (hostState.is(GRASS)) ore = LFC.block("kaolin_clay_grass").defaultBlockState();
                        else if (hostState.is(KAOLIN_REPLACEABLE))
                            ore = LFC.block(y - oy > -2 ? "red_kaolin_clay" : y - oy > -4 ? "pink_kaolin_clay" : "white_kaolin_clay").defaultBlockState();
                        else continue;
                    }
                    else
                    {
                        final WeightedStates states = target(hostState);
                        if (states == null) continue;
                        ore = states.get(random);
                    }
                    level.setBlock(cursor, ore, 3);
                    highest = cursor.getY();
                }
                if (indicator != null && highest != Integer.MIN_VALUE)
                {
                    indicator.place(level, random, cursor, x, z, highest, low, high);
                }
            }
        }
    }

    private static boolean hasLava(WorldGenLevel level, BlockPos.MutableBlockPos cursor, int x, int z)
    {
        if (level.isOutsideBuildHeight(-55)) return false;
        for (int dx = x - 4; dx <= x + 4; dx++)
            for (int dz = z - 4; dz <= z + 4; dz++)
                if (level.getFluidState(cursor.set(dx, -55, dz)).getType() == Fluids.LAVA) return true;
        return false;
    }

    private record Indicator(WeightedStates states, int depth, int rarity, int undergroundRarity, int count)
    {
        Indicator(JsonObject config)
        {
            this(new WeightedStates(config.getAsJsonArray("blocks")),
                config.get("depth").getAsInt(), config.get("rarity").getAsInt(), config.get("underground_rarity").getAsInt(),
                config.get("underground_count").getAsInt());
        }

        void place(WorldGenLevel level, RandomSource random, BlockPos.MutableBlockPos cursor, int x, int z, int highest, int low, int high)
        {
            if (rarity > 0 && random.nextInt(rarity) == 0)
            {
                final int px = scatter(random, x), pz = scatter(random, z);
                final int py = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, px, pz);
                if (level.isInsideBuildHeight(py) && Math.abs(py - highest) < depth) placeIndicator(level, cursor.set(px, py, pz), states.get(random));
            }
            for (int i = 0; i < count; i++)
            {
                if (undergroundRarity > 1 && random.nextInt(undergroundRarity) != 0) continue;
                final int px = scatter(random, x);
                final int py = low + (high > low ? random.nextInt(high - low) : 0) + random.nextInt(32) - random.nextInt(8);
                final int pz = scatter(random, z);
                if (py <= level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, px, pz) - 5)
                {
                    final BlockState state = states.get(random);
                    if (level.isInsideBuildHeight(py)) placeIndicator(level, cursor.set(px, py, pz), state);
                }
            }
        }

        private static int scatter(RandomSource random, int coordinate)
        {
            return coordinate + random.nextInt(15) - random.nextInt(15);
        }

        private static void placeIndicator(WorldGenLevel level, BlockPos pos, BlockState state)
        {
            final BlockState existing = level.getBlockState(pos);
            final var fluid = existing.getFluidState();
            final boolean emptyFluid = !fluid.isEmpty() && existing.getBlock() == fluid.getType().defaultFluidState().createLegacyBlock().getBlock();
            if (!existing.isAir() && !emptyFluid && !existing.is(REPLACEABLE)) return;
            if (!fluid.isEmpty())
            {
                if (state.hasProperty(StoneGroundFluid.FLUID) && StoneGroundFluid.canContain(fluid))
                {
                    if (fluid.getType() == RiverWater.RIVER) return;
                    state = StoneGroundFluid.fillForPlacement(state, fluid);
                }
                else if (state.hasProperty(BlockStateProperties.WATERLOGGED) && fluid.getType() == Fluids.WATER)
                    state = state.setValue(BlockStateProperties.WATERLOGGED, true);
                else return;
            }
            if (state.canSurvive(level, pos)) level.setBlock(pos, state, 3);
        }
    }

    private static final class WeightedStates
    {
        private final List<BlockState> states = new ArrayList<>();
        private final List<Double> cumulative = new ArrayList<>();
        private double total;

        WeightedStates(com.google.gson.JsonArray entries)
        {
            for (JsonElement value : entries)
            {
                final JsonObject entry = value.getAsJsonObject();
                final double weight = entry.has("weight") ? entry.get("weight").getAsDouble() : 1d;
                if (entries.size() == 1 || weight > 0)
                {
                    states.add(blockState(entry.get("block")));
                    total += weight;
                    cumulative.add(total);
                }
            }
            if (states.isEmpty()) throw new IllegalArgumentException("Empty vein state list");
        }

        BlockState get(RandomSource random)
        {
            // IWeighted.get(RandomSource) consumes a double even for a singleton.
            final double value = random.nextDouble() * total;
            for (int i = 0; i < states.size() - 1; i++)
            {
                if (value < cumulative.get(i)) return states.get(i);
            }
            return states.get(states.size() - 1);
        }
    }

    private sealed interface ShapeSampler permits Cluster, Disc, Pipe
    {
        default int skew() { return 0; }
    }

    private record Cluster(Metaballs3D balls) implements ShapeSampler {}

    private record Disc(Metaballs2D balls) implements ShapeSampler
    {
        float edge(int x, int z)
        {
            final float value = (float) balls.sample(x, z);
            return value > 1f ? Mth.clampedMap(value, 2f, 1f, 1f, 0.6f) : 0;
        }
    }

    private record PipeSettings(int minSkew, int maxSkew, int minSlant, int maxSlant, float sign)
    {
        PipeSettings(JsonObject config)
        {
            this(config.get("min_skew").getAsInt(), config.get("max_skew").getAsInt(),
                config.get("min_slant").getAsInt(), config.get("max_slant").getAsInt(), config.get("sign").getAsFloat());
        }

        Pipe create(RandomSource random, float angle)
        {
            return new Pipe(sign < random.nextFloat() ? 1 : -1, LegacyWorldgenMath.cos(angle), LegacyWorldgenMath.sin(angle),
                random.nextInt(minSkew, maxSkew + 1), random.nextInt(minSlant, maxSlant + 1));
        }
    }

    private record Pipe(int sign, float sx, float sz, int skew, int slant) implements ShapeSampler
    {
        boolean inside(int x, int y, int z, int size, int height)
        {
            final int distance = Math.abs(y);
            if (distance >= height) return false;
            final double noise = EDGE.noise(0.25 * x, 0.05 * y, 0.25 * z);
            final double scale = (double) y / height;
            x += skew * sx * scale;
            z += skew * sz * scale;
            final double yFactor = (double) sign * scale + 0.5D;
            double radius = size * (1 - yFactor) + (size - slant) * yFactor + noise;
            final int taper = height - 3 * size;
            if (distance > taper) radius = Mth.map(distance, taper, height, radius, -size);
            return x * x + z * z < radius * radius;
        }
    }
}
