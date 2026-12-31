/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.IdentityHashMap;
import java.util.Map;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

import net.dries007.tfc.fabric.world.chunkdata.RegionEnvironment;
import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.dries007.tfc.fabric.world.noise.Noise2D;
import net.dries007.tfc.fabric.world.noise.OpenSimplex2D;

/** TFC's climate-filtered mollisol forest-area feature. */
public final class MollisolArea implements Feature
{
    private static final MollisolArea INSTANCE = new MollisolArea();
    private static final MapCodec<MollisolArea> CODEC = MapCodec.unit(INSTANCE);
    private static final Noise2D NOISE = new OpenSimplex2D(913703L);

    public static void register()
    {
        Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("mollisol_area"), CODEC);
    }

    @Override public MapCodec<MollisolArea> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin)
    {
        if (!(generator instanceof TFCChunkGenerator)) return false;
        // The upstream placed feature applies in_square before count(2).
        final int x = origin.getX() + random.nextInt(16), z = origin.getZ() + random.nextInt(16);
        final GeologyRegion region = Geology.region(level);
        boolean placed = false;
        for (int i = 0; i < 2; i++)
        {
            final int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            final RegionEnvironment env = environment(level, region, x, z);
            final float u = (x & 15) / 16f, v = (z & 15) / 16f;
            final float average = env.temperature().getValue(u, v);
            final float temperature = average - Math.clamp((y - BiomeNoise.SEA_LEVEL_Y) * 0.16225f, 0f, 17.822f);
            final float rainfall = env.rainfall().getValue(u, v), variance = env.rainfallVariance().getValue(u, v);
            if (y >= -64 && y <= 320 && temperature >= -9 && temperature <= 3 && rainfall >= 250
                && variance >= -1 && variance <= 1 && env.forestType().getDensity() <= 3)
                placed |= placeArea(level, region, x & ~15, z & ~15);
        }
        return placed;
    }

    private static boolean placeArea(WorldGenLevel level, GeologyRegion region, int chunkX, int chunkZ)
    {
        final int center = density(level, region, chunkX, chunkZ);
        final int north = density(level, region, chunkX, chunkZ - 16), south = density(level, region, chunkX, chunkZ + 16);
        final int east = density(level, region, chunkX + 16, chunkZ), west = density(level, region, chunkX - 16, chunkZ);
        final double d00 = .25 * (center + west + north + density(level, region, chunkX - 16, chunkZ - 16));
        final double d10 = .25 * (center + east + north + density(level, region, chunkX + 16, chunkZ - 16));
        final double d01 = .25 * (center + west + south + density(level, region, chunkX - 16, chunkZ + 16));
        final double d11 = .25 * (center + east + south + density(level, region, chunkX + 16, chunkZ + 16));
        final Map<Block, BlockState> replacements = replacements();
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        boolean placed = false;
        for (int dx = -3; dx <= 18; dx++)
        {
            for (int dz = -3; dz <= 18; dz++)
            {
                final int x = chunkX + dx, z = chunkZ + dz;
                if (!(soilDensity(d00, d10, d01, d11, chunkX, chunkZ, dx, dz) >= .5)) continue;
                final int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
                for (int y = top - 7; y <= top; y++)
                {
                    if (!level.isInsideBuildHeight(y)) continue;
                    cursor.set(x, y, z);
                    final BlockState state = replacements.get(level.getBlockState(cursor).getBlock());
                    if (state != null)
                    {
                        level.setBlock(cursor, state, 2);
                        placed = true;
                    }
                }
            }
        }
        return placed;
    }

    static double soilDensity(double d00, double d10, double d01, double d11, int chunkX, int chunkZ, int dx, int dz)
    {
        final int cx = Math.clamp(dx, 0, 15), cz = Math.clamp(dz, 0, 15), x = chunkX + dx, z = chunkZ + dz;
        final double fx = smooth(cx * (1.0 / 15)), fz = smooth(cz * (1.0 / 15));
        final double forest = d00 + (d10 - d00) * fx + (d01 - d00) * fz + (d00 - d10 - d01 + d11) * fx * fz;
        double soil = 1 - Mth.clampedMap(forest + NOISE.noise(x * 0.05f, z * 0.05f), .75, 2.25, 0, 1);
        if (cx != dx || cz != dz)
        {
            final double edge = .5 - Math.abs(NOISE.noise(x, z));
            if (cx != dx) soil = Mth.clampedMap(Math.abs(cx - dx), 0, 4, soil, edge);
            if (cz != dz) soil = Mth.clampedMap(Math.abs(cz - dz), 0, 4, soil, edge);
        }
        return soil;
    }

    private static RegionEnvironment environment(WorldGenLevel level, GeologyRegion region, int x, int z)
    {
        final RegionEnvironment fallback = region.environment(x, z);
        return GeneratedChunkData.loaded(level, x, z, fallback).orElse(fallback);
    }

    private static int density(WorldGenLevel level, GeologyRegion region, int x, int z)
    {
        return environment(level, region, x, z).forestType().getDensity();
    }

    private static Map<Block, BlockState> replacements()
    {
        final Map<Block, BlockState> result = new IdentityHashMap<>();
        for (String type : new String[]{"dirt", "duff", "mud", "clay", "clay_duff", "rooted_dirt", "coarse_dirt", "grass", "clay_grass"})
        {
            final var target = BuiltInRegistries.BLOCK.getOptional(LFC.id(type + "/mollisol"));
            if (target.isEmpty()) continue;
            for (String variant : new String[]{"entisol", "aridisol", "oxisol"})
                BuiltInRegistries.BLOCK.getOptional(LFC.id(type + "/" + variant))
                    .ifPresent(block -> result.put(block, target.get().defaultBlockState()));
        }
        return result;
    }

    private static double smooth(double x) { return 3 * x * x - 2 * x * x * x; }

}
