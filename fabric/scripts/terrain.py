"""Adapt the upstream height, aquifer, and surface passes to Fabric's terrain stage."""
import re


def port_terrain(read, emit, header):
    def method(text, signature):
        start = text.index('    ' + signature)
        return text[start:text.index('\n    }', start) + 6]

    # The new NoiseColumn carries solids, air and fluids. The rock material
    # and its surface are applied when this column is written to a section.
    aquifer = read('world/TFCAquifer')
    aquifer = aquifer.replace(' implements Aquifer', '').replace('ChunkNoiseSamplingSettings', 'NoiseSettings')
    aquifer = aquifer.replace('import net.dries007.tfc.world.noise.NoiseSettings;',
                              'import net.minecraft.world.level.levelgen.NoiseSettings;\nimport static net.dries007.tfc.world.biome.BiomeNoise.SEA_LEVEL_Y;')
    aquifer = aquifer.replace('NormalNoise', 'Noise').replace('this.barrierNoise.getValue(', 'this.barrierNoise.get(')
    aquifer = aquifer.replace('(settings.firstCellY() + settings.cellCountY()) * settings.cellHeight()', 'settings.minY() + settings.height()')
    aquifer = aquifer.replace('settings.firstCellY() * settings.cellHeight()', 'settings.minY()')
    aquifer = aquifer.replace('ChunkBaseBlockSource baseBlockSource, ', '')
    aquifer = re.sub(r'    @Nullable\n    @Override\n    public BlockState computeSubstance.*?^    }\n', '', aquifer, flags=re.M | re.S)
    # Surface water remains fresh until salt and flowing river fluids are registered.
    aquifer = re.sub(r'^                if \(isSurfaceLevelAquifer\).*?^                }\n', '', aquifer, flags=re.M | re.S)
    aquifer = re.sub(r'^.*(?:baseBlockSource|isSurfaceLevelAquifer|levelgen\.(?:DensityFunction|Aquifer);).*\n', '', aquifer, flags=re.M)
    emit('world/TFCAquifer', aquifer)

    gen = read('world/TFCChunkGenerator')
    factories = gen[gen.index('    private Map<BiomeExtension, BiomeNoiseSampler> createBiomeSamplersForChunk'):
                    gen.index('    private TFCChunkGenerator copy()')]
    factories = factories.replace('@Nullable ChunkAccess chunk', '').replace('                sampler.prepare(this, chunk);\n', '')
    bedrock = method(gen, 'private void makeBedrock')
    bedrock = bedrock.replace('private void makeBedrock(ChunkAccess chunk)', 'public static void makeBedrock(ChunkAccess chunk, boolean flat)')
    bedrock = bedrock.replace('settings.flatBedrock()', 'flat').replace('chunkPos.x ', 'chunkPos.x() ').replace('chunkPos.z ', 'chunkPos.z() ')
    emit('world/TerrainSamplers', header + '''package net.dries007.tfc.world;

import java.util.EnumMap;
import java.util.Map;
import com.google.common.collect.ImmutableMap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

import net.dries007.tfc.world.biome.BiomeExtension;
import net.dries007.tfc.world.biome.BiomeNoise;
import net.dries007.tfc.world.biome.TFCBiomes;
import net.dries007.tfc.world.noise.Noise2D;
import net.dries007.tfc.world.river.RiverBlendType;
import net.dries007.tfc.world.river.RiverNoiseSampler;
import net.dries007.tfc.world.shore.ShoreBlendType;
import net.dries007.tfc.world.shore.ShoreNoiseSampler;
import net.dries007.tfc.world.volcano.CenteredFeatureBlendType;
import net.dries007.tfc.world.volcano.CenteredFeatureNoiseSampler;

// Mutable samplers belong to one terrain worker. A column resets them before reading.
public final class TerrainSamplers
{
    private final Seed seed;
    final Map<BiomeExtension, BiomeNoiseSampler> biomes;
    final Map<RiverBlendType, RiverNoiseSampler> rivers;
    final Map<ShoreBlendType, ShoreNoiseSampler> shores;
    final Map<CenteredFeatureBlendType, CenteredFeatureNoiseSampler> volcanoes;
    final Noise2D tide;

    public TerrainSamplers(long levelSeed)
    {
        seed = Seed.of(levelSeed);
        biomes = createBiomeSamplersForChunk();
        rivers = createRiverSamplersForChunk();
        shores = createShoreSamplersForChunk();
        volcanoes = createVolcanoSamplersForChunk();
        tide = BiomeNoise.shoreTideLevelNoise(seed);
    }

''' + factories + bedrock + '\n}\n')

    filler = read('world/ChunkNoiseFiller')
    perimeter = filler[filler.index('    public static final int[] EXTERIOR_POINTS'):filler.index('    // Initialized from the chunk')]
    aquifer_height = method(filler, 'public void sampleAquiferSurfaceHeight')
    aquifer_height = aquifer_height[:aquifer_height.index('        if (debugAquiferSurfaceHeight)')] + '    }'
    aquifer_height = aquifer_height.replace('        final boolean debugAquiferSurfaceHeight = false;\n', '')
    sample = method(gen, 'private BiomeExtension sampleBiomeNoRiver').replace('customBiomeSource', 'biomeSource')
    helpers = [sample, aquifer_height, method(filler, 'private double sampleRiverDistSq'),
               method(filler, 'private double calculateNoiseAtHeight'), method(filler, 'public double[] createSlopeMap'),
               method(read('world/surface/SurfaceManager'), 'private double sampleSlope').replace('private double', 'public static double')]
    emit('world/ChunkNoiseFiller', header + '''package net.dries007.tfc.world;

import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import net.minecraft.core.QuartPos;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.synth.Noise;
import org.jetbrains.annotations.Nullable;

import net.dries007.tfc.world.biome.BiomeExtension;
import net.dries007.tfc.world.biome.BiomeSourceExtension;
import net.dries007.tfc.world.region.RegionPartition;
import net.dries007.tfc.world.region.RiverEdge;
import net.dries007.tfc.world.region.Units;
import net.dries007.tfc.world.river.MidpointFractal;
import net.dries007.tfc.world.river.RiverBlendType;
import net.dries007.tfc.world.river.RiverInfo;
import net.dries007.tfc.world.river.RiverNoiseSampler;
import net.dries007.tfc.world.shore.ShoreBlendType;
import net.dries007.tfc.world.shore.ShoreNoiseSampler;

public final class ChunkNoiseFiller extends ChunkHeightFiller
{
''' + perimeter + '''    private final int chunkMinX, chunkMinZ;
    private final int[] surfaceHeight = new int[256];
    private final TFCAquifer aquifer;
    private final NoiseSettings settings;
    private int surfaceIntegrityDepth;

    public ChunkNoiseFiller(ChunkPos pos, BiomeSourceExtension source, TerrainSamplers samplers, NoiseSettings settings,
                            int seaLevel, PositionalRandomFactory fork, Noise barrier)
    {
        super(ChunkBiomeSampler.sampleBiomes(pos, (x, z) -> source.getBiomeExtensionNoRiver(QuartPos.fromBlock(x), QuartPos.fromBlock(z)),
                BiomeExtension::biomeBlendType), source, samplers.biomes, samplers.rivers, samplers.shores, samplers.volcanoes, seaLevel, samplers.tide);
        this.settings = settings;
        chunkMinX = pos.getMinBlockX();
        chunkMinZ = pos.getMinBlockZ();
        aquifer = new TFCAquifer(pos, settings, seaLevel, fork, barrier);
        sampleAquiferSurfaceHeight(this::sampleBiomeNoRiver);
    }

    @Override
    protected void updateLocalCaches(Object2DoubleMap<BiomeExtension> weights, BiomeExtension biome, @Nullable RiverInfo river,
                                     double height, double beforeVolcano, boolean salty, int depth)
    {
        surfaceIntegrityDepth = depth;
        surfaceHeight[localX + localZ * 16] = (int) height;
    }

    public NoiseColumn fillColumn(int x, int z, @Nullable java.util.BitSet fluidUpdates)
    {
        setupColumn(x, z);
        prepareColumnBiomeWeights();
        final int height = (int) sampleColumnHeightAndBiome(biomeWeights1, true);
        final NoiseColumn result = new NoiseColumn(settings.minY(), settings.height());
        final int top = Math.min(result.maxBlockY(), Math.max(height, seaLevel));
        for (int y = top; y >= settings.minY(); y--)
        {
            final double density = calculateNoiseAtHeight(y, height, surfaceIntegrityDepth);
            final BlockState state = aquifer.sampleState(x, y, z, density);
            if (state == null || y == settings.minY())
            {
                result.setSolid(y);
            }
            else if (!state.isAir())
            {
                result.setFluid(y, state);
                if (fluidUpdates != null && aquifer.shouldScheduleFluidUpdate()) fluidUpdates.set(y - settings.minY());
            }
        }
        return result;
    }

''' + '\n\n'.join(helpers) + '\n}\n')

    # Reuse TFC's depth, slope and underwater transitions with the current
    # material palette. Special surface builders plug in separately.
    surface = read('world/surface/builder/NormalSurfaceBuilder')
    surface = surface.replace(' implements SurfaceBuilderFactory.Invariant', '').replace('    @Override\n', '')
    surface = surface.replace('import net.dries007.tfc.world.surface.SurfaceState;', 'import net.dries007.tfc.world.surface.SurfaceBuilderContext.SurfaceState;')
    surface = surface.replace('import net.dries007.tfc.world.surface.SurfaceStates;\n', '').replace('SurfaceStates.', 'SurfaceState.')
    emit('world/surface/builder/NormalSurfaceBuilder', surface)
    context = read('world/surface/SurfaceBuilderContext')
    depth = context[context.index('    public int calculateAltitudeSlopeSurfaceDepth'):context.index('    public int getPreVolcanicHeight')]
    emit('world/surface/SurfaceBuilderContext', header + '''package net.dries007.tfc.world.surface;

import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.NoiseColumn;

public final class SurfaceBuilderContext
{
    public enum SurfaceState { RAW, TOP_GRASS_TO_GRAVEL, MID_DIRT_TO_GRAVEL, UNDER_GRAVEL, GRAVEL }

    private final int seaLevel;
    private final SurfaceState[] layers;
    private NoiseColumn column;
    private double slope;

    public SurfaceBuilderContext(int seaLevel, int height)
    {
        this.seaLevel = seaLevel;
        this.layers = new SurfaceState[height];
    }

    public void start(NoiseColumn column, double slope)
    {
        this.column = column;
        this.slope = slope;
        java.util.Arrays.fill(layers, SurfaceState.RAW);
    }

    public int getSeaLevel() { return seaLevel; }
    // NoiseColumn.SOLID is null in 26.4.1. TFC surface builders require actual block states.
    private static final BlockState ROCK = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
    public BlockState getBlockState(int y) { return column.isSolid(y) ? ROCK : column.getBlock(y); }
    public boolean isDefaultBlock(BlockState state) { return state == ROCK; }
    public void setBlockState(int y, SurfaceState state) { layers[y - column.minBlockY()] = state; }
    public SurfaceState layer(int y) { return layers[y - column.minBlockY()]; }

''' + depth + '}\n')
