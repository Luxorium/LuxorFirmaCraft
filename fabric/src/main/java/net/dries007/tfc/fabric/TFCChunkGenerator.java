/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.BitSet;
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
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import net.dries007.tfc.fabric.world.ChunkNoiseFiller;
import net.dries007.tfc.fabric.world.TerrainSamplers;
import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.dries007.tfc.fabric.world.biome.BiomeSourceExtension.SpawnSettings;
import net.dries007.tfc.fabric.world.biome.RegionBiomeSource;
import net.dries007.tfc.fabric.world.surface.SurfaceBuilderContext;
import net.dries007.tfc.fabric.world.surface.builder.NormalSurfaceBuilder;

/** Adapts TFC's column, aquifer and surface passes to the combined terrain stage. */
final class TFCChunkGenerator extends ChunkGenerator
{
    static final MapCodec<TFCChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        BiomeSource.CODEC.fieldOf("biome_source").forGetter(TFCChunkGenerator::getBiomeSource),
        NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(g -> g.noiseSettings),
        RegistryOps.retrieveGetter(Registries.NOISE)
    ).apply(instance, TFCChunkGenerator::new));

    private final Holder<NoiseGeneratorSettings> noiseSettings;
    private final HolderGetter<NormalNoise> noises;
    private final RegionBiomeSource source;
    private volatile WorldState world;

    private TFCChunkGenerator(BiomeSource source, Holder<NoiseGeneratorSettings> settings, HolderGetter<NormalNoise> noises)
    {
        super(source);
        if (!(source instanceof RegionBiomeSource region)) throw new IllegalArgumentException("Expected tfc:overworld biome source");
        this.source = region;
        this.noiseSettings = settings;
        this.noises = noises;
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

    private record WorldState(long seed, GeologyRegion region, RegionBiomeSource source, PositionalRandomFactory fork,
                              Noise barrier, ThreadLocal<Worker> workers)
    {
        ChunkNoiseFiller filler(ChunkPos pos, NoiseSettings settings)
        {
            return new ChunkNoiseFiller(pos, source, workers.get().samplers, settings, BiomeNoise.SEA_LEVEL_Y, fork, barrier);
        }
    }

    synchronized WorldState initialize(long seed)
    {
        if (world != null && world.seed == seed) return world;
        final GeologyRegion region = GeologyRegion.get(seed);
        final RegionBiomeSource bound = (RegionBiomeSource) source.copy();
        region.bind(bound);
        region.bind(source);
        final PositionalRandomFactory fork = new XoroshiroRandomSource(region.aquiferSeed).forkPositional();
        return world = new WorldState(seed, region, bound, fork, Noises.instantiate(noises, fork, Noises.AQUIFER_BARRIER),
            ThreadLocal.withInitial(() -> new Worker(seed)));
    }

    private WorldState world(RandomState random)
    {
        final WorldState current = world;
        return current != null && current.seed == random.seed() ? current : initialize(random.seed());
    }

    @Override
    public ChunkPos getOrigin(RandomState random)
    {
        final var settings = GeologyRegion.SETTINGS;
        final SpawnSettings spawn = new SpawnSettings(settings.get("spawn_distance").getAsInt(),
            settings.get("spawn_center_x").getAsInt(), settings.get("spawn_center_z").getAsInt());
        return ChunkPos.containing(world(random).source.findSpawnBiome(spawn, new XoroshiroRandomSource(random.seed())));
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random)
    {
        final NoiseSettings settings = noiseSettings.value().noiseSettings().clampToHeightAccessor(level);
        if (settings.height() <= 0) return new NoiseColumn(settings.minY(), 0);
        final WorldState state = world(random);
        final Worker worker = state.workers.get();
        final ChunkPos pos = new ChunkPos(x >> 4, z >> 4);
        if (!pos.equals(worker.lastPos) || !settings.equals(worker.lastSettings))
        {
            worker.query = state.filler(pos, settings);
            worker.lastPos = pos;
            worker.lastSettings = settings;
        }
        return worker.query.fillColumn(x, z, null);
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState random,
        StructureManager structures, WorldGenRegion level, Set<Holder<Biome>> biomes)
    {
        final NoiseSettings settings = noiseSettings.value().noiseSettings().clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
        if (settings.height() <= 0) return CompletableFuture.completedFuture(chunk);
        final WorldState state = world(random);
        return CompletableFuture.supplyAsync(() -> fillChunk(chunk, settings, state), Util.backgroundExecutor().forName("tfc_terrain"));
    }

    private ChunkAccess fillChunk(ChunkAccess chunk, NoiseSettings settings, WorldState state)
    {
        final ChunkPos pos = chunk.getPos();
        final ChunkNoiseFiller filler = state.filler(pos, settings);
        final NoiseColumn[] columns = new NoiseColumn[256];
        final BitSet[] updates = new BitSet[256];
        for (int i = 0; i < 256; i++)
        {
            updates[i] = new BitSet();
            columns[i] = filler.fillColumn(pos.getBlockX(i & 15), pos.getBlockZ(i >> 4), updates[i]);
        }

        final double[] slopes = filler.createSlopeMap();
        final SurfaceBuilderContext surface = new SurfaceBuilderContext(getSeaLevel(), settings.height());
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        final LevelChunkSection[] sections = chunk.getSections();
        final int minY = settings.minY();
        final int first = chunk.getSectionIndex(minY);
        final int last = chunk.getSectionIndex(minY + settings.height() - 1);
        int acquired = first;
        try
        {
            for (; acquired <= last; acquired++) sections[acquired].acquire();
            for (int i = 0; i < 256; i++)
            {
                final int dx = i & 15, dz = i >> 4;
                final int x = pos.getBlockX(dx), z = pos.getBlockZ(dz);
                final NoiseColumn column = columns[i];
                final int floor = column.findTopSolidBlockY();
                final GeologyLayers.Rock[] rocks = GeologyRegion.LAYERS.column(state.region, x, z, floor, minY);
                surface.start(column, ChunkNoiseFiller.sampleSlope(slopes, dx, dz));
                NormalSurfaceBuilder.INSTANCE.buildSurface(surface, floor, minY);
                for (int y = column.topBlockY(); y >= minY; y--)
                {
                    BlockState block = column.getBlock(y);
                    if (block == NoiseColumn.AIR) continue;
                    if (block == NoiseColumn.SOLID)
                    {
                        final GeologyLayers.Rock rock = rocks[y - minY];
                        block = switch (surface.layer(y))
                        {
                            case TOP_GRASS_TO_GRAVEL -> Blocks.GRASS_BLOCK.defaultBlockState();
                            case MID_DIRT_TO_GRAVEL -> Blocks.DIRT.defaultBlockState();
                            case UNDER_GRAVEL, GRAVEL -> rock.gravel();
                            case RAW -> y > minY && column.getBlock(y - 1) == NoiseColumn.AIR ? rock.hardened() : rock.raw();
                        };
                    }
                    sections[chunk.getSectionIndex(y)].setBlockState(dx, y & 15, dz, block, false);
                    if (updates[i].get(y - minY)) chunk.markPosForPostProcessing(cursor.set(x, y, z));
                }
            }
            if (first == 0 && minY == chunk.getMinY())
                TerrainSamplers.makeBedrock(chunk, GeologyRegion.SETTINGS.get("flat_bedrock").getAsBoolean());
        }
        finally
        {
            while (acquired > first) sections[--acquired].release();
        }
        return chunk;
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
        info.accept("LuxorFirmaCraft", "Regional terrain");
    }
}
