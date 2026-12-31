/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import net.dries007.tfc.fabric.util.Helpers;
import net.dries007.tfc.fabric.world.Seed;
import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.dries007.tfc.fabric.world.noise.Noise2D;
import net.dries007.tfc.fabric.world.noise.Noise3D;
import net.dries007.tfc.fabric.world.surface.SurfaceBuilderContext;

/** Cold-ocean surface extension, adapted from TFC's shore builder. */
final class TerrainFrozenOcean
{
    private final Noise3D pillar, roof, surface;
    private final Noise2D patternedIce;
    private final int temperatureScale;

    TerrainFrozenOcean(long worldSeed, int temperatureScale)
    {
        final Seed seed = Seed.of(worldSeed);
        final RandomSource random = seed.fork();
        pillar = LegacyTerrainNoise.create(random, -6, 1, 1, 1, 1);
        roof = LegacyTerrainNoise.create(random, -3, 1);
        surface = LegacyTerrainNoise.create(random, -6, 1, 1, 1);
        patternedIce = BiomeNoise.seaIceNoise(Seed.of(worldSeed).next());
        this.temperatureScale = temperatureScale;
    }

    void build(SurfaceBuilderContext context, int x, int z, int startY, int endY, int oceanFloor,
        float averageTemperature, RandomSource random)
    {
        final int seaLevel = context.getSeaLevel();
        if (startY > seaLevel) return;
        final float maximum = maximumAnnualTemperature(z, averageTemperature);
        if (maximum > 2) return;

        final double baseNoise = Math.min(Math.abs(surface.noise(x, 0, z) * 8.25), pillar.noise(x * 1.28, 0, z * 1.28) * 15);
        if (baseNoise > 1.8)
        {
            final float temperatureFactor = Mth.clampedMap(maximum, -1, 2, 1, 0.5f);
            final float depthFactor = Mth.clampedMap(oceanFloor, seaLevel - 20, seaLevel - 6, 1, 0);
            final double pillarNoise = Math.abs(roof.noise(x * 1.17, 0, z * 1.17) * 1.5);
            double icebergMax = temperatureFactor * depthFactor * Math.min(baseNoise * baseNoise * 1.2, Math.ceil(pillarNoise * 30) + 11);
            if (icebergMax >= 2)
            {
                final double icebergMin = seaLevel - icebergMax - 7;
                icebergMax += seaLevel;
                final int snowDepth = 2 + random.nextInt(4);
                final int snowBoundary = seaLevel + 18 + random.nextInt(10);
                int placedSnow = 0;
                for (int y = Math.max(startY, (int) icebergMax + 1); y >= endY; y--)
                {
                    final BlockState state = context.getBlockState(y);
                    if ((state.isAir() && y < icebergMax && random.nextDouble() > 0.01)
                        || (isWater(state) && y > (int) icebergMin && y < seaLevel && icebergMin != 0 && random.nextDouble() > 0.15))
                    {
                        if (placedSnow <= snowDepth && y > snowBoundary)
                        {
                            context.setBlockState(y, Blocks.SNOW_BLOCK.defaultBlockState());
                            placedSnow++;
                        }
                        else context.setBlockState(y, Blocks.PACKED_ICE.defaultBlockState());
                    }
                }
                return;
            }
        }
        final boolean placeIce = maximum < -0.5 || (maximum <= 1.5
            && patternedIce.noise(x, z) > Mth.clampedMap(maximum, 1.5, -0.5, 0.3, 0.04));
        if (placeIce && isWater(context.getBlockState(seaLevel - 1)))
            BuiltInRegistries.BLOCK.getOptional(LFC.id("sea_ice"))
                .ifPresent(block -> context.setBlockState(seaLevel - 1, block.defaultBlockState()));
    }

    private float maximumAnnualTemperature(int z, float average)
    {
        if (temperatureScale == 0) return average;
        final float scale = temperatureScale;
        final int adjusted = z - (int) (scale / 2);
        final int poleToPole = (int) (scale * 2);
        if (poleToPole * 2 == 0) return average;
        final boolean north = Math.floorMod(adjusted, poleToPole * 2) > poleToPole;
        final float month = (north ? 1 : -1) * Helpers.triangle(-18f, 0f, 1f / (4f * scale), z - scale / 2);
        return average + month;
    }

    private static boolean isWater(BlockState state)
    {
        return state.is(Blocks.WATER) || state.is(RiverWater.SALT_BLOCK);
    }
}
