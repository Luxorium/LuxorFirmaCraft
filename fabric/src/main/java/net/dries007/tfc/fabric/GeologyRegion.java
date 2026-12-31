/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.google.gson.JsonObject;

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
import net.dries007.tfc.fabric.world.region.RegionGenerator;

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
    final GeologySettings settings;
    final GeologyLayers layers;
    final long aquiferSeed;
    private final RegionGenerator generator;
    private final ThreadLocal<Grid> climateGrid = ThreadLocal.withInitial(Grid::new);
    private final ConcurrentArea<ForestType> forests;
    private final ConcurrentArea<BiomeExtension> biomes;
    final ThreadLocal<Area> rocks;
    final Noise2D height, skewX, skewZ;

    private GeologyRegion(long levelSeed)
    {
        this(levelSeed, null);
    }

    static GeologyRegion create(long seed, java.util.Optional<GeologySettings> settings)
    {
        return new GeologyRegion(seed, settings.orElse(null));
    }

    private GeologyRegion(long levelSeed, GeologySettings worldSettings)
    {
        seed = levelSeed;
        settings = worldSettings;
        layers = worldSettings == null ? LAYERS : new GeologyLayers(worldSettings.rockLayerSettings());
        final Seed sequence = Seed.of(seed);
        final RegionGenerator.Settings regionSettings = worldSettings == null ? new RegionGenerator.Settings(
            SETTINGS.get("continentalness").getAsFloat(), SETTINGS.get("finite_continents").getAsBoolean(),
            SETTINGS.get("temperature_scale").getAsInt(), constant("temperature_constant"),
            SETTINGS.get("rainfall_scale").getAsInt(), constant("rainfall_constant"), layers::isKarst)
            : new RegionGenerator.Settings(worldSettings.continentalness(), worldSettings.finiteContinents(),
                worldSettings.temperatureScale(), worldSettings.temperatureConstant(),
                worldSettings.rainfallScale(), worldSettings.rainfallConstant(), layers::isKarst);
        generator = new RegionGenerator(regionSettings, sequence);
        rocks = ThreadLocal.withInitial(TFCLayers.createOverworldRockLayer(generator, sequence.next()));
        height = new OpenSimplex2D(sequence.next()).octaves(3).scaled(43, 63).spread(0.014f);
        skewX = new OpenSimplex2D(sequence.next()).octaves(2).scaled(-1.8f, 1.8f).spread(0.01f);
        skewZ = new OpenSimplex2D(sequence.next()).octaves(2).scaled(-1.8f, 1.8f).spread(0.01f);
        final long forestSeed = sequence.next();
        forests = new ConcurrentArea<>(TFCLayers.createOverworldForestLayer(forestSeed, IArtist.nope()), ForestType::valueOf);
        biomes = new ConcurrentArea<>(TFCLayers.createRegionBiomeLayer(generator, sequence), TFCLayers::getFromLayerId);
        aquiferSeed = sequence.next();
    }

    void bind(RegionBiomeSource source)
    {
        source.initRandomState(generator, biomes);
    }

    private static float constant(String key)
    {
        return SETTINGS.has(key) ? SETTINGS.get(key).getAsFloat() : 0f;
    }

    RegionEnvironment environment(int x, int z)
    {
        // The climate layers are immutable. Reuse them between features on this worker.
        final Grid grid = climateGrid.get();
        final int cx = x & ~15, cz = z & ~15;
        if (grid.environment == null || grid.x != cx || grid.z != cz)
        {
            grid.environment = RegionEnvironment.sample(generator, forests, cx, cz);
            grid.x = cx;
            grid.z = cz;
        }
        return grid.environment;
    }

    Geology.Climate climate(int x, int z)
    {
        final RegionEnvironment env = environment(x, z);
        final float u = (x & 15) / 16f, v = (z & 15) / 16f;
        return new Geology.Climate(env.temperature().getValue(u, v), env.rainfall().getValue(u, v),
            env.rainfallVariance().getValue(u, v), env.divergence().getValue(u, v));
    }

    private static final class Grid
    {
        int x, z;
        RegionEnvironment environment;
    }
}
