/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.google.gson.JsonObject;
import net.minecraft.util.Mth;

import net.dries007.tfc.fabric.util.IArtist;
import net.dries007.tfc.fabric.world.Seed;
import net.dries007.tfc.fabric.world.biome.BiomeExtension;
import net.dries007.tfc.fabric.world.biome.RegionBiomeSource;
import net.dries007.tfc.fabric.world.chunkdata.ForestType;
import net.dries007.tfc.fabric.world.chunkdata.RegionEnvironment;
import net.dries007.tfc.fabric.world.layer.TFCLayers;
import net.dries007.tfc.fabric.world.layer.framework.Area;
import net.dries007.tfc.fabric.world.layer.framework.ConcurrentArea;
import net.dries007.tfc.fabric.world.noise.Noise2D;
import net.dries007.tfc.fabric.world.noise.OpenSimplex2D;
import net.dries007.tfc.fabric.world.region.Region;
import net.dries007.tfc.fabric.world.region.RegionGenerator;
import net.dries007.tfc.fabric.world.region.Units;

/** Seeded region and rock layers shared by terrain, climate and vegetation. */
final class GeologyRegion
{
    static final JsonObject SETTINGS = Geology.template("overworld").getAsJsonObject("dimensions")
        .getAsJsonObject("minecraft:overworld").getAsJsonObject("generator").getAsJsonObject("tfc_settings");

    static final GeologyLayers LAYERS = new GeologyLayers();
    private static volatile GeologyRegion active;

    static GeologyRegion get(long seed)
    {
        final GeologyRegion region = active;
        return region != null && region.seed == seed ? region : create(seed);
    }

    private static synchronized GeologyRegion create(long seed)
    {
        if (active == null || active.seed != seed) active = new GeologyRegion(seed);
        return active;
    }

    static synchronized void clear()
    {
        active = null;
    }

    private final long seed;
    final long aquiferSeed;
    private final RegionGenerator generator;
    private final ThreadLocal<Grid> climateGrid = ThreadLocal.withInitial(Grid::new);
    private final ConcurrentArea<ForestType> forests;
    private final ConcurrentArea<BiomeExtension> biomes;
    final ThreadLocal<Area> rocks;
    final Noise2D height, skewX, skewZ, tuff;

    private GeologyRegion(long levelSeed)
    {
        seed = levelSeed;
        final Seed sequence = Seed.of(seed);
        final RegionGenerator.Settings settings = new RegionGenerator.Settings(
            SETTINGS.get("continentalness").getAsFloat(), SETTINGS.get("finite_continents").getAsBoolean(),
            SETTINGS.get("temperature_scale").getAsInt(), 5f, SETTINGS.get("rainfall_scale").getAsInt(), 250f, LAYERS::isKarst);
        generator = new RegionGenerator(settings, sequence);
        rocks = ThreadLocal.withInitial(TFCLayers.createOverworldRockLayer(generator, sequence.next()));
        height = new OpenSimplex2D(sequence.next()).octaves(3).scaled(43, 63).spread(0.014f);
        skewX = new OpenSimplex2D(sequence.next()).octaves(2).scaled(-1.8f, 1.8f).spread(0.01f);
        skewZ = new OpenSimplex2D(sequence.next()).octaves(2).scaled(-1.8f, 1.8f).spread(0.01f);
        final long forestSeed = sequence.next();
        forests = new ConcurrentArea<>(TFCLayers.createOverworldForestLayer(forestSeed, IArtist.nope()), ForestType::valueOf);
        biomes = new ConcurrentArea<>(TFCLayers.createRegionBiomeLayer(generator, sequence), TFCLayers::getFromLayerId);
        aquiferSeed = sequence.next();
        tuff = new OpenSimplex2D(forestSeed).octaves(2).spread(0.006f);
    }

    void bind(RegionBiomeSource source)
    {
        source.initRandomState(generator, biomes);
    }

    RegionEnvironment environment(int x, int z)
    {
        return RegionEnvironment.sample(generator, forests, x & ~15, z & ~15);
    }

    Geology.Climate climate(int x, int z)
    {
        final Grid grid = climateGrid.get();
        final int gx = Units.blockToGrid(x), gz = Units.blockToGrid(z);
        if (grid.x != gx || grid.z != gz)
        {
            grid.a = generator.getOrCreateRegionPoint(gx, gz);
            grid.b = generator.getOrCreateRegionPoint(gx + 1, gz);
            grid.c = generator.getOrCreateRegionPoint(gx, gz + 1);
            grid.d = generator.getOrCreateRegionPoint(gx + 1, gz + 1);
            grid.x = gx;
            grid.z = gz;
        }
        final float du = (float) (Units.blockToGridExact(x) - gx), dv = (float) (Units.blockToGridExact(z) - gz);
        return new Geology.Climate(
            interpolate(du, dv, grid.a.temperature, grid.b.temperature, grid.c.temperature, grid.d.temperature),
            interpolate(du, dv, grid.a.rainfall, grid.b.rainfall, grid.c.rainfall, grid.d.rainfall),
            interpolate(du, dv, grid.a.rainfallVariance, grid.b.rainfallVariance, grid.c.rainfallVariance, grid.d.rainfallVariance),
            interpolate(du, dv, grid.a.divergence, grid.b.divergence, grid.c.divergence, grid.d.divergence));
    }

    private static float interpolate(float x, float z, float a, float b, float c, float d)
    {
        return Mth.lerp(z, Mth.lerp(x, a, b), Mth.lerp(x, c, d));
    }

    private static final class Grid
    {
        int x = Integer.MIN_VALUE, z = Integer.MIN_VALUE;
        Region.Point a, b, c, d;
    }
}
