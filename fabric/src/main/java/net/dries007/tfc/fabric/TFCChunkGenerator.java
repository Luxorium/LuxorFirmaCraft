/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.BitSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import net.dries007.tfc.fabric.world.ChunkNoiseFiller;
import net.dries007.tfc.fabric.world.TerrainSamplers;
import net.dries007.tfc.fabric.world.TFCAquifer;
import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.dries007.tfc.fabric.world.biome.BiomeSourceExtension.SpawnSettings;
import net.dries007.tfc.fabric.world.biome.RegionBiomeSource;
import net.dries007.tfc.fabric.world.noise.NoiseSampler;
import net.dries007.tfc.fabric.world.surface.SurfaceBuilderContext;

/** Adapts TFC's column, aquifer and surface passes to the combined terrain stage. */
public final class TFCChunkGenerator extends ChunkGenerator
{
    static final MapCodec<TFCChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        BiomeSource.CODEC.fieldOf("biome_source").forGetter(TFCChunkGenerator::getBiomeSource),
        NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(g -> g.noiseSettings),
        GeologySettings.CODEC.optionalFieldOf("tfc_settings").forGetter(g -> g.tfcSettings),
        RegistryOps.retrieveGetter(Registries.NOISE),
        RegistryOps.retrieveGetter(Registries.DENSITY_FUNCTION)
    ).apply(instance, TFCChunkGenerator::new));

    private final Holder<NoiseGeneratorSettings> noiseSettings;
    private final HolderGetter<NormalNoise> noises;
    private final HolderGetter<DensityFunction> functions;
    private final Optional<GeologySettings> tfcSettings;
    private final RegionBiomeSource source;
    private volatile WorldState world;

    private TFCChunkGenerator(BiomeSource source, Holder<NoiseGeneratorSettings> settings,
        Optional<GeologySettings> tfcSettings, HolderGetter<NormalNoise> noises, HolderGetter<DensityFunction> functions)
    {
        super(source);
        if (!(source instanceof RegionBiomeSource region)) throw new IllegalArgumentException("Expected tfc:overworld biome source");
        this.source = region;
        this.noiseSettings = settings;
        this.tfcSettings = tfcSettings;
        this.noises = noises;
        this.functions = functions;
    }

    Optional<GeologySettings> worldSettings()
    {
        return tfcSettings;
    }

    TFCChunkGenerator withSettings(GeologySettings settings)
    {
        return new TFCChunkGenerator((BiomeSource) source.copy(), noiseSettings, Optional.of(settings), noises, functions);
    }

    private static final class Worker
    {
        final TerrainSamplers samplers;
        ChunkPos lastPos;
        NoiseSettings lastSettings;
        ChunkNoiseFiller query;

        Worker(long seed)
        {
            samplers = new TerrainSamplers(seed);
        }
    }

    private record WorldState(long seed, GeologyRegion region, RegionBiomeSource source, NoiseSampler sampler,
        TerrainFrozenOcean frozenOcean, ThreadLocal<Worker> workers)
    {
        ChunkNoiseFiller filler(ChunkPos pos, NoiseSettings settings, Beardifier beardifier)
        {
            return new ChunkNoiseFiller(pos, source, workers.get().samplers, settings, BiomeNoise.SEA_LEVEL_Y, sampler, beardifier);
        }
    }

    synchronized WorldState initialize(long seed)
    {
        if (world != null && world.seed == seed) return world;
        final GeologyRegion region = GeologyRegion.create(seed, tfcSettings);
        final RegionBiomeSource bound = (RegionBiomeSource) source.copy();
        region.bind(bound);
        region.bind(source);
        final int temperatureScale = tfcSettings.map(GeologySettings::temperatureScale)
            .orElseGet(() -> GeologyRegion.SETTINGS.get("temperature_scale").getAsInt());
        return world = new WorldState(seed, region, bound, new NoiseSampler(region.aquiferSeed, noises, functions, noiseSettings.value()), new TerrainFrozenOcean(seed, temperatureScale),
            ThreadLocal.withInitial(() -> new Worker(seed)));
    }

    GeologyRegion region(long seed)
    {
        final WorldState current = world;
        return (current != null && current.seed == seed ? current : initialize(seed)).region();
    }

    private WorldState world(RandomState random)
    {
        final WorldState current = world;
        return current != null && current.seed == random.seed() ? current : initialize(random.seed());
    }

    @Override
    public ChunkGeneratorStructureState createState(net.minecraft.core.HolderLookup<net.minecraft.world.level.levelgen.structure.StructureSet> structures, RandomState random, long seed)
    {
        final ChunkGeneratorStructureState state = super.createState(structures, random, seed);
        ClimateStructurePlacement.bind(state, this);
        return state;
    }

    @Override
    public ChunkPos getOrigin(RandomState random)
    {
        return spawnOrigin(random.seed());
    }

    public ChunkPos spawnOrigin(long seed)
    {
        final var settings = GeologyRegion.SETTINGS;
        final SpawnSettings spawn = tfcSettings.map(s -> new SpawnSettings(s.spawnDistance(), s.spawnCenterX(), s.spawnCenterZ()))
            .orElseGet(() -> new SpawnSettings(settings.get("spawn_distance").getAsInt(),
                settings.get("spawn_center_x").getAsInt(), settings.get("spawn_center_z").getAsInt()));
        return ChunkPos.containing(initialize(seed).source.findSpawnBiome(spawn, new XoroshiroRandomSource(seed)));
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random)
    {
        final NoiseSettings settings = noiseSettings.value().noiseSettings().clampToHeightAccessor(level);
        if (settings.height() <= 0) return new NoiseColumn(settings.minY(), 0);
        return queryFiller(x, z, settings, world(random)).fillColumn(x, z, null);
    }

    @Override
    public int getFirstFreeHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random)
    {
        // TFC 1.21 getBaseHeight uses its blended pre-carving terrain height for
        // every heightmap type, including ocean-floor and structure queries.
        final NoiseSettings settings = noiseSettings.value().noiseSettings().clampToHeightAccessor(level);
        return settings.height() <= 0 ? settings.minY() : (int) queryFiller(x, z, settings, world(random)).sampleHeight(x, z);
    }

    private static ChunkNoiseFiller queryFiller(int x, int z, NoiseSettings settings, WorldState state)
    {
        final Worker worker = state.workers.get();
        final ChunkPos pos = new ChunkPos(x >> 4, z >> 4);
        if (!pos.equals(worker.lastPos) || !settings.equals(worker.lastSettings))
        {
            worker.query = state.filler(pos, settings, Beardifier.EMPTY);
            worker.lastPos = pos;
            worker.lastSettings = settings;
        }
        return worker.query;
    }

    @Override
    public CompletableFuture<ChunkAccess> createStructures(HolderGetter.Provider registries,
        ChunkGeneratorStructureState state, StructureManager structures, ChunkAccess chunk,
        StructureTemplateManager templates, ResourceKey<Level> dimension)
    {
        final ChunkPos pos = chunk.getPos();
        final GeologyRegion region = region(state.getLevelSeed());
        GeneratedChunkData.prepareStructureClimate(chunk, region.environment(pos.getMinBlockX(), pos.getMinBlockZ()));
        return super.createStructures(registries, state, structures, chunk, templates, dimension);
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState random,
        StructureManager structures, WorldGenRegion level, Set<Holder<Biome>> biomes)
    {
        final NoiseSettings settings = noiseSettings.value().noiseSettings().clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
        if (settings.height() <= 0) return CompletableFuture.completedFuture(chunk);
        final WorldState state = world(random);
        return CompletableFuture.supplyAsync(() -> fillChunk(chunk, settings, state, structures), Util.backgroundExecutor().forName("tfc_terrain"));
    }

    private ChunkAccess fillChunk(ChunkAccess chunk, NoiseSettings settings, WorldState state, StructureManager structures)
    {
        final ChunkPos pos = chunk.getPos();
        final ChunkNoiseFiller filler = state.filler(pos, settings, Beardifier.forStructuresInChunk(structures, pos));
        final NoiseColumn[] columns = new NoiseColumn[256];
        final BitSet[] updates = new BitSet[256];
        final BitSet airMask = new BitSet(settings.height() * 256);
        final var preliminary = state.region.environment(pos.getMinBlockX(), pos.getMinBlockZ());
        for (int i = 0; i < 256; i++)
        {
            updates[i] = new BitSet();
            columns[i] = filler.fillColumn(pos.getBlockX(i & 15), pos.getBlockZ(i >> 4), updates[i]);
            boolean belowSolid = false;
            for (int y = columns[i].topBlockY(); y >= settings.minY(); y--)
            {
                final BlockState stateAt = columns[i].getBlock(y);
                if (stateAt == NoiseColumn.SOLID) belowSolid = true;
                else if (belowSolid && (stateAt == NoiseColumn.AIR || !stateAt.getFluidState().isEmpty()))
                    airMask.set(CaveMask.index(i & 15, y, i >> 4, settings.minY()));
            }
            // Bedrock replaces the floor after filling. As in TFC, the AIR carving
            // mask retains its original cells for the seeded decoration passes.
            columns[i].setSolid(settings.minY());
        }

        final int[] terrainSurface = filler.surfaceHeights();
        final var environment = GeneratedChunkData.complete(chunk, preliminary, terrainSurface, filler.aquiferSurfaceHeights());

        final double[] slopes = filler.createSlopeMap();
        final SurfaceBuilderContext surface = new SurfaceBuilderContext(getSeaLevel(), settings.height());
        final TerrainSurfaceRules surfaceRules = new TerrainSurfaceRules(state.seed, state.source, pos.getBlockX(8), pos.getBlockZ(8), state.frozenOcean);
        final var surfaceRandom = new XoroshiroRandomSource(pos.x() * 1842639486192314L, pos.z() * 579238196380231L);
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        final LevelChunkSection[] sections = chunk.getSections();
        final int minY = settings.minY();
        final int first = chunk.getSectionIndex(minY);
        final int last = chunk.getSectionIndex(minY + settings.height() - 1);
        int acquired = first;
        try
        {
            for (; acquired <= last; acquired++) sections[acquired].acquire();
            for (int n = 0; n < 256; n++)
            {
                final int dx = n >> 4, dz = n & 15, i = dx + 16 * dz;
                final int x = pos.getBlockX(dx), z = pos.getBlockZ(dz);
                final NoiseColumn column = columns[i];
                final int floor = column.findTopSolidBlockY();
                final float u = dx / 16f, v = dz / 16f;
                final float temperature = environment.temperature().getValue(u, v);
                final float rainfall = environment.rainfall().getValue(u, v);
                final float groundwater = environment.baseGroundwater().getValue(u, v);
                final float rainVariance = environment.rainfallVariance().getValue(u, v);
                final double slope = ChunkNoiseFiller.sampleSlope(slopes, dx, dz);
                // Water and ice can rise above the floor. Sample through sea level for this column,
                // without shifting the geological layers or reusing the previous column’s rock.
                final int shore = Math.clamp(getSeaLevel(), minY, minY + settings.height() - 1);
                int maxY = Math.max(shore, column.topBlockY());
                GeologyLayers.Rock[] rocks = state.region.layers.column(state.region, x, z, terrainSurface[i], minY, maxY);
                final GeologyLayers.Rock cursorRock = rocks[Math.clamp(0, minY, maxY) - minY];
                surface.start(column, slope, x, z, groundwater, rainfall, filler.surfaceBiomeWeight(dx, dz));
                surface.setRockTraits(cursorRock.karst(), cursorRock.mafic());
                surfaceRules.build(surface, filler.surfaceBiome(dx, dz), filler.originalBiome(dx, dz),
                    filler.surfaceBiomeWeight(dx, dz), slope, groundwater, rainfall, temperature, surfaceRandom,
                    x, z, column.topBlockY() + 1, floor, minY, filler.preVolcanicHeight(dx, dz));
                if (surface.topBlockY() > maxY)
                {
                    maxY = surface.topBlockY();
                    rocks = state.region.layers.column(state.region, x, z, terrainSurface[i], minY, maxY);
                }
                final GeologyLayers.Rock seaLevelRock = rocks[shore - minY];
                boolean seenSolid = false;
                for (int y = surface.topBlockY(); y >= minY; y--)
                {
                    BlockState block = column.getBlock(y);
                    if (surface.layer(y) == SurfaceBuilderContext.SurfaceState.FRESH_WATER)
                        block = Blocks.WATER.defaultBlockState();
                    else if (surface.layer(y) == SurfaceBuilderContext.SurfaceState.CUSTOM)
                        block = surface.customState(y);
                    if (block == NoiseColumn.SOLID || (surface.layer(y) == SurfaceBuilderContext.SurfaceState.CUSTOM
                        && !block.isAir() && block.getFluidState().isEmpty())) seenSolid = true;
                    if (block == NoiseColumn.AIR)
                    {
                        if (!seenSolid) continue;
                        block = Blocks.CAVE_AIR.defaultBlockState();
                    }
                    if (block == NoiseColumn.SOLID)
                    {
                        final GeologyLayers.Rock rock = rocks[y - minY];
                        final var layer = surface.layer(y);
                        block = TerrainSurfaceSoil.select(layer, x, y, z, getSeaLevel(), temperature, rainfall,
                            groundwater, rainVariance, rock.raw(), rock.gravel(), rock.sand(), seaLevelRock.sand(), rock.cobble(), seaLevelRock.mafic());
                        if (layer == SurfaceBuilderContext.SurfaceState.TOP_GRASS_TO_GRAVEL
                            || layer == SurfaceBuilderContext.SurfaceState.TOP_GRASS_TO_SAND
                            || layer == SurfaceBuilderContext.SurfaceState.VOLCANIC_TOP_GRASS_TO_GRAVEL
                            || layer == SurfaceBuilderContext.SurfaceState.VOLCANIC_TOP_GRASS_TO_LOCAL_GRAVEL
                            || layer == SurfaceBuilderContext.SurfaceState.ATOLL_GRASS_TO_WHITE_SAND
                            || layer == SurfaceBuilderContext.SurfaceState.ATOLL_GRASS_TO_YELLOW_SAND
                            || layer == SurfaceBuilderContext.SurfaceState.ATOLL_GRASS_TO_PINK_SAND
                            || layer == SurfaceBuilderContext.SurfaceState.VOLCANIC_TOP_GRASS_TO_TUFF_GRAVEL
                            || layer == SurfaceBuilderContext.SurfaceState.VOLCANIC_TOP_GRASS_TO_GRANITE_GRAVEL
                            || layer == SurfaceBuilderContext.SurfaceState.VOLCANIC_TOP_GRASS_TO_DIORITE_GRAVEL)
                            chunk.markPosForPostProcessing(cursor.set(x, y, z));
                    }
                    sections[chunk.getSectionIndex(y)].setBlockState(dx, y & 15, dz, block, false);
                    if (updates[i].get(y - minY)) chunk.markPosForPostProcessing(cursor.set(x, y, z));
                }
            }
            if (first == 0 && minY == chunk.getMinY())
                TerrainSamplers.makeBedrock(chunk, tfcSettings.map(GeologySettings::flatBedrock)
                    .orElseGet(() -> GeologyRegion.SETTINGS.get("flat_bedrock").getAsBoolean()));
        }
        finally
        {
            while (acquired > first) sections[--acquired].release();
        }
        TerrainCarvers.apply(chunk, filler, state.seed, settings, getSeaLevel(), airMask, state.source);
        Erosion.rememberSalinity(chunk, filler.salinity());
        CaveMask.set(chunk, settings.minY(), airMask);
        return chunk;
    }

    TFCAquifer erosionAquifer(WorldGenLevel level, ChunkAccess chunk)
    {
        final var heights = GeneratedChunkData.aquiferSurfaceHeights(chunk);
        if (heights.isEmpty()) return null;
        final WorldState current = initialize(level.getSeed());
        final NoiseSettings settings = noiseSettings.value().noiseSettings().clampToHeightAccessor(chunk);
        final TFCAquifer aquifer = new TFCAquifer(chunk.getPos(), settings, getSeaLevel(), current.sampler.positionalRandomFactory, current.sampler.barrierNoise);
        aquifer.setSurfaceHeights(heights.get());
        return aquifer;
    }

    boolean erosionSalty(WorldGenLevel level, int x, int z)
    {
        return initialize(level.getSeed()).source.getBiomeExtension(net.minecraft.core.QuartPos.fromBlock(x), net.minecraft.core.QuartPos.fromBlock(z)).isSalty();
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures)
    {
        VegetationDecoration.apply(level, chunk, structures, this);
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level)
    {
        if (noiseSettings.value().disableMobGeneration()) return;
        final ChunkPos pos = level.getCenter();
        final WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(RandomSupport.generateUniqueSeed()));
        random.setDecorationSeed(level.getSeed(), pos.getMinBlockX(), pos.getMinBlockZ());
        NaturalSpawner.spawnMobsForChunkGeneration(level, pos.getWorldPosition().atY(level.getMaxY()), pos, random);
    }

    @Override protected MapCodec<? extends ChunkGenerator> codec() { return CODEC; }
    @Override public int getMinY() { return noiseSettings.value().noiseSettings().minY(); }
    @Override public int getGenDepth() { return noiseSettings.value().noiseSettings().height(); }
    @Override public int getSeaLevel() { return BiomeNoise.SEA_LEVEL_Y; }

    @Override
    public void addDebugScreenInfo(BiConsumer<String, String> info, RandomState random, BlockPos pos, SamplerContext context)
    {
        final WorldState state = world(random);
        final int x = pos.getX(), z = pos.getZ();
        final int surface = getFirstFreeHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
            LevelHeightAccessor.create(getMinY(), getGenDepth()), random);
        final var biome = state.source.getBiomeExtension(net.minecraft.core.QuartPos.fromBlock(x), net.minecraft.core.QuartPos.fromBlock(z));
        info.accept("TFC generator", "Regional terrain, seed " + random.seed());
        info.accept("TFC regional biome", biome.key().identifier().toString());
        if (pos.getY() >= getMinY() && pos.getY() < getMinY() + getGenDepth())
            state.region.layers.debug(state.region, x, pos.getY(), z, surface, info);
        else info.accept("TFC rock", "Outside generation height");
    }
}
