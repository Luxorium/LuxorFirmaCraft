/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReferenceArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

import net.dries007.tfc.fabric.world.noise.Metaballs2D;
import net.dries007.tfc.fabric.world.noise.Metaballs3D;
import net.dries007.tfc.fabric.world.noise.Noise3D;
import net.dries007.tfc.fabric.world.noise.OpenSimplex3D;

/** VeinFeature's per-origin random streams, evaluated only within the current chunk. */
final class GeologyVein
{
    private static final Noise3D EDGE = new OpenSimplex3D(15189385L).octaves(2).scaled(0, -9);

    private enum Shape { CLUSTER, DISC, PIPE, KAOLIN }

    private final Map<Block, BlockState[]> targets = new IdentityHashMap<>();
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
        if (!template.matches("[a-z0-9_]+")) throw new IllegalArgumentException("Invalid vein name " + template);
        final JsonObject spec = Geology.template("vein/" + template);
        final JsonObject config = spec.getAsJsonObject("config");
        shape = switch (spec.get("type").getAsString())
        {
            case "tfc:cluster_vein" -> Shape.CLUSTER;
            case "tfc:disc_vein" -> Shape.DISC;
            case "tfc:pipe_vein" -> Shape.PIPE;
            case "tfc:kaolin_disc_vein" -> Shape.KAOLIN;
            default -> throw new IllegalArgumentException("Unknown vein type in " + template);
        };
        final RandomSupport.Seed128bit seed = RandomSupport.seedFromHashOf(config.get("random_name").getAsString());
        salt = seed.seedLo() ^ seed.seedHi();
        rarity = config.get("rarity").getAsInt();
        density = config.get("density").getAsFloat();
        minY = config.get("min_y").getAsInt();
        maxY = config.get("max_y").getAsInt();
        size = config.get(shape == Shape.PIPE ? "radius" : "size").getAsInt();
        height = shape == Shape.CLUSTER ? size : config.get("height").getAsInt();
        project = config.has("project") && config.get("project").getAsBoolean();
        offset = config.has("project_offset") && config.get("project_offset").getAsBoolean();
        nearLava = config.has("near_lava") && config.get("near_lava").getAsBoolean();
        indicator = config.has("indicator") && shape != Shape.KAOLIN ? new Indicator(config.getAsJsonObject("indicator")) : null;
        pipe = shape == Shape.PIPE ? new PipeSettings(config) : null;

        for (JsonElement entry : config.getAsJsonArray("blocks"))
        {
            final JsonObject rule = entry.getAsJsonObject();
            final List<BlockState> choices = new ArrayList<>();
            for (JsonElement value : rule.getAsJsonArray("with"))
            {
                final JsonObject choice = value.getAsJsonObject();
                final int weight = choice.has("weight") ? choice.get("weight").getAsInt() : 1;
                final BlockState state = block(choice.get("block")).defaultBlockState();
                choices.addAll(Collections.nCopies(weight, state));
            }
            final BlockState[] weighted = choices.toArray(BlockState[]::new);
            for (JsonElement host : rule.getAsJsonArray("replace")) targets.put(block(host), weighted);
        }
    }

    private static Block block(JsonElement id)
    {
        return LFC.block(id.getAsString().substring("tfc:".length()));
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
        final long seed = level.getSeed();
        final int reach = 1 + ((size + (pipe == null ? 0 : pipe.maxSkew)) >> 4);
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
                if (shape == Shape.KAOLIN)
                {
                    final Geology.Climate climate = Geology.climateAt(level.getSeed(), x, z);
                    if (climate.temperature() < 18f || climate.rainfall() < 300f) continue;
                }
                // A disc's horizontal profile is constant for the entire column.
                final float edge = sampler instanceof Disc disc ? disc.edge(x - ox, z - oz) : 1f;
                int highest = Integer.MIN_VALUE;
                for (int y = low; y <= high; y++)
                {
                    if (!level.isInsideBuildHeight(y + surface)) continue;
                    final float threshold = random.nextFloat();
                    if (threshold >= density * edge) continue;
                    final boolean inside = switch (sampler)
                    {
                        case Cluster cluster -> cluster.balls.inside(x - ox, y - oy, z - oz);
                        case Pipe pipe -> pipe.inside(x - ox, y - oy, z - oz, size, height);
                        case Disc ignored -> shape == Shape.KAOLIN || threshold < density * edge
                            * Mth.clampedMap(Math.abs(y - oy), 0.7f * height, height, 1f, 0.4f);
                    };
                    if (!inside) continue;
                    cursor.set(x, y + surface, z);
                    final Block host = chunk.getBlockState(cursor).getBlock();
                    final BlockState ore;
                    if (shape == Shape.KAOLIN)
                    {
                        if (host != Blocks.GRASS_BLOCK && host != Blocks.DIRT && host != Blocks.CLAY && host != Blocks.COARSE_DIRT) continue;
                        ore = LFC.block(y - oy > -2 ? "red_kaolin_clay" : y - oy > -4 ? "pink_kaolin_clay" : "white_kaolin_clay").defaultBlockState();
                    }
                    else
                    {
                        final BlockState[] states = targets.get(host);
                        if (states == null) continue;
                        ore = states[random.nextInt(states.length)];
                    }
                    chunk.setBlockState(cursor, ore);
                    highest = cursor.getY();
                }
                if (indicator != null && highest != Integer.MIN_VALUE)
                {
                    indicator.place(level, random, cursor, x, z, highest, low, high);
                }
            }
        }
    }

    // SoilDiscFeature settings for shallow and deep river deposits.
    static void placeDeposits(WorldGenLevel level, ChunkAccess chunk, RandomSource random, GeologyLayers layers, int startX, int startZ)
    {
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (String mineral : Ores.DEPOSITS)
        {
            for (int pass = 0; pass < 2; pass++)
            {
                final boolean deep = pass == 1;
                if (random.nextInt(deep ? 24 : 12) != 0) continue;
                final int ox = startX + random.nextInt(16), oz = startZ + random.nextInt(16);
                final int surface = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, ox, oz);
                final var biome = level.getBiome(cursor.set(ox, surface, oz));
                if (!biome.is(BiomeTags.IS_RIVER) && (biome.is(BiomeTags.IS_OCEAN) || !level.getBlockState(cursor).is(Blocks.WATER))) continue;
                final int oy = deep ? random.nextInt(40, 64) : surface;
                final int radius = deep ? random.nextInt(3, 10) : random.nextInt(1, 3);
                final int thickness = deep ? 3 : 2;
                final Metaballs2D shape = Metaballs2D.simple(new XoroshiroRandomSource(random.nextLong(), random.nextLong()), radius * 2);
                for (int x = Math.max(startX, ox - radius); x <= Math.min(startX + 15, ox + radius); x++)
                {
                    for (int z = Math.max(startZ, oz - radius); z <= Math.min(startZ + 15, oz + radius); z++)
                    {
                        if (!shape.inside(x - ox, z - oz)) continue;
                        for (int y = oy - thickness; y <= oy + thickness; y++)
                        {
                            if (!level.isInsideBuildHeight(y) || random.nextFloat() >= 0.9f) continue;
                            final BlockState host = chunk.getBlockState(cursor.set(x, y, z));
                            final GeologyLayers.Rock rock = layers.rock(host.getBlock());
                            if (rock != null && host == (deep ? rock.raw() : rock.gravel()))
                            {
                                chunk.setBlockState(cursor, LFC.block("deposit/" + mineral + "/" + rock.id()).defaultBlockState());
                            }
                        }
                    }
                }
            }
        }
    }

    private static boolean hasLava(WorldGenLevel level, BlockPos.MutableBlockPos cursor, int x, int z)
    {
        if (level.isOutsideBuildHeight(-55)) return false;
        for (int dx = x - 4; dx <= x + 4; dx++)
            for (int dz = z - 4; dz <= z + 4; dz++)
                if (level.getBlockState(cursor.set(dx, -55, dz)).is(Blocks.LAVA)) return true;
        return false;
    }

    private record Indicator(BlockState state, int depth, int rarity, int undergroundRarity, int count)
    {
        Indicator(JsonObject config)
        {
            this(block(config.getAsJsonArray("blocks").get(0).getAsJsonObject().get("block")).defaultBlockState(),
                config.get("depth").getAsInt(), config.get("rarity").getAsInt(), config.get("underground_rarity").getAsInt(),
                config.get("underground_count").getAsInt());
        }

        void place(WorldGenLevel level, RandomSource random, BlockPos.MutableBlockPos cursor, int x, int z, int highest, int low, int high)
        {
            if (rarity > 0 && random.nextInt(rarity) == 0)
            {
                final int px = scatter(random, x), pz = scatter(random, z);
                final int py = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, px, pz);
                if (level.isInsideBuildHeight(py) && Math.abs(py - highest) < depth) Geology.placeOnGround(level, cursor.set(px, py, pz), state);
            }
            for (int i = 0; i < count; i++)
            {
                if (undergroundRarity > 1 && random.nextInt(undergroundRarity) != 0) continue;
                final int px = scatter(random, x), pz = scatter(random, z);
                final int py = low + random.nextInt(Math.max(1, high - low)) + random.nextInt(32) - random.nextInt(8);
                if (level.isInsideBuildHeight(py) && py <= level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, px, pz) - 5)
                {
                    Geology.placeOnGround(level, cursor.set(px, py, pz), state);
                }
            }
        }

        private static int scatter(RandomSource random, int coordinate)
        {
            return (coordinate & ~15) + ((coordinate + random.nextInt(15) - random.nextInt(15)) & 15);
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
            return new Pipe(sign < random.nextFloat() ? 1 : -1, Mth.cos(angle), Mth.sin(angle),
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
            double radius = size - slant * (sign * scale + 0.5) + noise;
            final int taper = height - 3 * size;
            if (distance > taper) radius = Mth.map(distance, taper, height, radius, -size);
            return x * x + z * z < radius * radius;
        }
    }
}
