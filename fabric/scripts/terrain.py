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
    aquifer = aquifer.replace('import net.minecraft.world.level.levelgen.synth.NormalNoise;',
                              'import net.dries007.tfc.world.noise.Noise3D;')
    aquifer = aquifer.replace('NormalNoise', 'Noise3D').replace('this.barrierNoise.getValue(', 'this.barrierNoise.noise(')
    aquifer = aquifer.replace('(settings.firstCellY() + settings.cellCountY()) * settings.cellHeight()', 'settings.minY() + settings.height()')
    aquifer = aquifer.replace('settings.firstCellY() * settings.cellHeight()', 'settings.minY()')
    aquifer = aquifer.replace('ChunkBaseBlockSource baseBlockSource, ', '')
    aquifer = re.sub(r'    @Nullable\n    @Override\n    public BlockState computeSubstance.*?^    }\n', '', aquifer, flags=re.M | re.S)
    aquifer = re.sub(r'^                if \(isSurfaceLevelAquifer\).*?^                }\n', '', aquifer, flags=re.M | re.S)
    aquifer = re.sub(r'^.*(?:baseBlockSource|isSurfaceLevelAquifer|levelgen\.(?:DensityFunction|Aquifer);).*\n', '', aquifer, flags=re.M)
    aquifer = aquifer.replace('int z, double terrainNoise)', 'int z, double terrainNoise, boolean salty)')
    aquifer = aquifer.replace('                state = entry1.at(y);', '''                state = entry1.at(y);
                if (salty && entry1.fluidY == SEA_LEVEL_Y && state == Blocks.WATER.defaultBlockState())
                    state = net.dries007.tfc.RiverWater.SALT_BLOCK.defaultBlockState();''')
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
    cave_state = method(filler, 'private BlockState calculateBlockStateAtNoise')
    cave_state = cave_state[:cave_state.index('        mutableDensityFunctionContext.cursor()')] + '''        if (beardifier != Beardifier.EMPTY)
            terrainAndCaveNoise += beardifier.sampleValue(SamplerContext.EMPTY_UNCACHED, blockX, y, blockZ);
        return aquifer.sampleState(blockX, y, blockZ, terrainAndCaveNoise, columnSalty);
    }'''
    cave_fields = filler[filler.index('    // Noise Caves'):filler.index('    // Aquifer + Noise')]
    helpers = [cave_state, sample, aquifer_height, method(filler, 'private double sampleRiverDistSq'),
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
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.dries007.tfc.world.noise.ChunkNoiseSamplingSettings;
import net.dries007.tfc.world.noise.NoiseSampler;
import net.dries007.tfc.world.noise.TrilinearInterpolator;
import org.jetbrains.annotations.Nullable;

import net.dries007.tfc.world.biome.BiomeExtension;
import net.dries007.tfc.world.biome.BiomeBlendType;
import net.dries007.tfc.world.biome.BiomeSourceExtension;
import net.dries007.tfc.world.biome.TFCBiomes;
import net.dries007.tfc.world.region.RegionPartition;
import net.dries007.tfc.world.region.RiverEdge;
import net.dries007.tfc.world.region.Units;
import net.dries007.tfc.world.river.MidpointFractal;
import net.dries007.tfc.world.river.Flow;
import net.dries007.tfc.world.river.RiverBlendType;
import net.dries007.tfc.world.river.RiverInfo;
import net.dries007.tfc.world.river.RiverNoiseSampler;
import net.dries007.tfc.world.shore.ShoreBlendType;
import net.dries007.tfc.world.shore.ShoreNoiseSampler;

public final class ChunkNoiseFiller extends ChunkHeightFiller
{
''' + perimeter + '''    private final int chunkMinX, chunkMinZ;
    private final int[] surfaceHeight = new int[256];
    private final int[] preVolcanicHeight = new int[256];
    private final BiomeExtension[] surfaceBiomes = new BiomeExtension[256];
    private final BiomeExtension[] originalBiomes = new BiomeExtension[256];
    private final double[] surfaceBiomeWeights = new double[256];
    private final TFCAquifer aquifer;
    private final NoiseSettings settings;
    private int surfaceIntegrityDepth;
    private final Beardifier beardifier;
    private final TrilinearInterpolator[] caves;
    private final Flow[] riverFlows = new Flow[25];
    private final RegionPartition.Point riverPoint;
    private boolean columnSalty;
    private final boolean[] columnSaltiness = new boolean[256];
    private BiomeExtension columnBiome;
    private static final int CELL_WIDTH = 4, CELL_HEIGHT = 8;

''' + cave_fields + '''

    public ChunkNoiseFiller(ChunkPos pos, BiomeSourceExtension source, TerrainSamplers samplers, NoiseSettings settings,
                            int seaLevel, NoiseSampler sampler, Beardifier beardifier)
    {
        super(ChunkBiomeSampler.sampleBiomes(pos, (x, z) -> source.getBiomeExtensionNoRiver(QuartPos.fromBlock(x), QuartPos.fromBlock(z)),
                BiomeExtension::biomeBlendType), source, samplers.biomes, samplers.rivers, samplers.shores, samplers.volcanoes, seaLevel, samplers.tide);
        this.settings = settings;
        chunkMinX = pos.getMinBlockX();
        chunkMinZ = pos.getMinBlockZ();
        this.beardifier = beardifier;
        aquifer = new TFCAquifer(pos, settings, seaLevel, sampler.positionalRandomFactory, sampler.barrierNoise);
        final int bottom = Math.floorDiv(settings.minY(), CELL_HEIGHT);
        final int end = Math.ceilDiv(settings.minY() + settings.height(), CELL_HEIGHT);
        final ChunkNoiseSamplingSettings grid = new ChunkNoiseSamplingSettings(settings.minY(), 16 / CELL_WIDTH,
            end - bottom, CELL_WIDTH, CELL_HEIGHT, chunkMinX / CELL_WIDTH, bottom, chunkMinZ / CELL_WIDTH);
        caves = new TrilinearInterpolator[] {
            noiseCaves = new TrilinearInterpolator(grid, sampler.noiseCaves),
            noodleToggle = new TrilinearInterpolator(grid, sampler.noodleToggle),
            noodleThickness = new TrilinearInterpolator(grid, sampler.noodleThickness),
            noodleRidgeA = new TrilinearInterpolator(grid, sampler.noodleRidgeA),
            noodleRidgeB = new TrilinearInterpolator(grid, sampler.noodleRidgeB)
        };
        riverPoint = source.getPartition(chunkMinX, chunkMinZ);
        for (int quartX = 0; quartX < 5; quartX++)
            for (int quartZ = 0; quartZ < 5; quartZ++)
            {
                setupColumn(chunkMinX + (quartX << 2), chunkMinZ + (quartZ << 2));
                final RiverInfo info = sampleRiverEdge(riverPoint);
                riverFlows[quartX + 5 * quartZ] = info != null && info.normDistSq() < 0.28 ? info.flow() : Flow.NONE;
            }
        sampleAquiferSurfaceHeight(this::sampleBiomeNoRiver);
    }

    @Override
    protected RiverInfo sampleRiverInfo(boolean useCache)
    {
        return sampleRiverEdge(useCache ? riverPoint : biomeSource.getPartition(blockX, blockZ));
    }

    @Override
    protected void updateLocalCaches(Object2DoubleMap<BiomeExtension> weights, BiomeExtension biome, @Nullable RiverInfo river,
                                     double height, double beforeVolcano, boolean salty, int depth)
    {
        surfaceIntegrityDepth = depth;
        surfaceHeight[localX + localZ * 16] = (int) height;
        final int index = localX + 16 * localZ;
        preVolcanicHeight[index] = (int) beforeVolcano;
        originalBiomes[index] = biome;
        if (height <= seaLevel + 1 && river != null && river.normDistSq() < 1.1 && biome.hasRivers())
            biome = TFCBiomes.RIVER;
        surfaceBiomes[index] = biome;
        surfaceBiomeWeights[index] = weights.getOrDefault(biome, 0.5);
        columnBiome = biome;
        double oceanWeight = 0;
        for (Object2DoubleMap.Entry<BiomeExtension> entry : weights.object2DoubleEntrySet())
            if (entry.getKey().biomeBlendType() == BiomeBlendType.OCEAN) oceanWeight += entry.getDoubleValue();
        final double biomeWeight = weights.getOrDefault(biome, 0.5);
        columnSalty = (biome != TFCBiomes.RIVER && height <= seaLevel && oceanWeight >= 0.05)
            || (salty && (biome.isSalty() || (biomeWeight <= 0.5 && biome != TFCBiomes.RIVER)));
        columnSaltiness[index] = columnSalty;
    }

    public BiomeExtension surfaceBiome(int localX, int localZ) { return surfaceBiomes[localX + 16 * localZ]; }
    public BiomeExtension originalBiome(int localX, int localZ) { return originalBiomes[localX + 16 * localZ]; }
    public int preVolcanicHeight(int localX, int localZ) { return preVolcanicHeight[localX + 16 * localZ]; }
    public double surfaceBiomeWeight(int localX, int localZ) { return surfaceBiomeWeights[localX + 16 * localZ]; }
    public int[] surfaceHeights() { return surfaceHeight.clone(); }
    public int[] aquiferSurfaceHeights() { return aquifer.surfaceHeights().clone(); }
    public boolean[] salinity() { return columnSaltiness.clone(); }
    @Nullable public BlockState sampleCarverState(int x, int y, int z)
    { return aquifer.sampleState(x, y, z, 0, columnSaltiness[(x & 15) + 16 * (z & 15)]); }

    public NoiseColumn fillColumn(int x, int z, @Nullable java.util.BitSet fluidUpdates)
    {
        setupColumn(x, z);
        prepareColumnBiomeWeights();
        final int height = (int) sampleColumnHeightAndBiome(biomeWeights1, true);
        final int cellX = localX / CELL_WIDTH, cellZ = localZ / CELL_WIDTH;
        final float riverX = (float) (localX % CELL_WIDTH) / CELL_WIDTH, riverZ = (float) (localZ % CELL_WIDTH) / CELL_WIDTH;
        final Flow flow = columnBiome.hasRivers() ? Flow.lerp(riverFlows[cellX + 5 * cellZ],
            riverFlows[(cellX + 1) + 5 * cellZ], riverFlows[cellX + 5 * (cellZ + 1)],
            riverFlows[(cellX + 1) + 5 * (cellZ + 1)], riverX, riverZ) : Flow.NONE;
        final NoiseColumn result = new NoiseColumn(settings.minY(), settings.height());
        final int top = Math.min(result.maxBlockY(), Math.max(height, seaLevel));
        final int firstCellY = Math.floorDiv(settings.minY(), CELL_HEIGHT);
        final double dx = (double) (localX % CELL_WIDTH) / CELL_WIDTH;
        final double dz = (double) (localZ % CELL_WIDTH) / CELL_WIDTH;
        for (int y = top; y >= settings.minY(); y--)
        {
            final int iy = Math.floorMod(y, CELL_HEIGHT);
            if (y == top || iy == CELL_HEIGHT - 1)
            {
                final int cellY = Math.floorDiv(y, CELL_HEIGHT) - firstCellY;
                for (TrilinearInterpolator cave : caves)
                    cave.select(localX / CELL_WIDTH, cellY, localZ / CELL_WIDTH, dx, dz);
            }
            final double dy = (double) iy / CELL_HEIGHT;
            for (TrilinearInterpolator cave : caves) cave.updateForY(dy);
            final double density = calculateNoiseAtHeight(y, height, surfaceIntegrityDepth);
            BlockState state = calculateBlockStateAtNoise(y, density);
            if (state != null && state.getFluidState().getType() == net.minecraft.world.level.material.Fluids.WATER
                && flow != Flow.NONE && y >= Math.min(seaLevel - 4, height))
                state = net.dries007.tfc.RiverWater.RIVER_BLOCK.defaultBlockState().setValue(net.dries007.tfc.RiverWater.FLOW, flow);
            // Full generation records buried fluids and air before placing bedrock.
            // Standalone height queries still see the final solid floor.
            if (state == null || (fluidUpdates == null && y == settings.minY()))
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
    public enum SurfaceState { RAW, TOP_GRASS_TO_GRAVEL, MID_DIRT_TO_GRAVEL, UNDER_GRAVEL, GRAVEL,
        TOP_GRASS_TO_SAND, MID_DIRT_TO_SAND, VOLCANIC_TOP_GRASS_TO_GRAVEL, VOLCANIC_MID_DIRT_TO_GRAVEL,
        VOLCANIC_TOP_GRASS_TO_LOCAL_GRAVEL, VOLCANIC_MID_DIRT_TO_LOCAL_GRAVEL,
        SAND, RIVER_SAND, SNOWY_SAND, SNOWY_RAW, MUD, DRY_MUD, SALTED_EARTH, SHORE_SURFACE, SHORE_UNDERLAYER, SHORE_SAND, SHORE_SANDSTONE,
        RARE_SHORE_SAND, RARE_SHORE_SANDSTONE, OCEAN_MUD, SNOW, PACKED_ICE, BLUE_ICE, MORAINE, SNOWY_MORAINE,
        COBBLE, SNOWY_COBBLE, SNOWY_GRAVEL, SAND_AND_GRAVEL, SNOWY_SAND_AND_GRAVEL,
        BASALT, BASALT_GRAVEL, BASALT_COBBLE, BASALT_MORAINE, SNOWY_BASALT, SNOWY_BASALT_GRAVEL,
        SNOWY_BASALT_COBBLE, SNOWY_BASALT_MORAINE, VOLCANIC_SHORE_SAND, VOLCANIC_SHORE_SANDSTONE, TUFF, TUFF_GRAVEL,
        WHITE_SAND, YELLOW_SAND, PINK_SAND, LIMESTONE, DOLOMITE, FRESH_WATER,
        ATOLL_GRASS_TO_WHITE_SAND, ATOLL_GRASS_TO_YELLOW_SAND, ATOLL_GRASS_TO_PINK_SAND,
        GRANITE, GRANITE_GRAVEL, DIORITE, DIORITE_GRAVEL,
        VOLCANIC_TOP_GRASS_TO_TUFF_GRAVEL, VOLCANIC_MID_DIRT_TO_TUFF_GRAVEL,
        VOLCANIC_TOP_GRASS_TO_GRANITE_GRAVEL, VOLCANIC_MID_DIRT_TO_GRANITE_GRAVEL,
        VOLCANIC_TOP_GRASS_TO_DIORITE_GRAVEL, VOLCANIC_MID_DIRT_TO_DIORITE_GRAVEL, CUSTOM }

    private final int seaLevel;
    private final SurfaceState[] layers;
    private final BlockState[] customStates;
    private NoiseColumn column;
    private double slope;
    private float groundwater;
    private double weight;
    private final net.minecraft.core.BlockPos.MutableBlockPos pos = new net.minecraft.core.BlockPos.MutableBlockPos();
    private boolean shoreRequested;
    private net.dries007.tfc.world.biome.BiomeExtension tuffRingBiome;
    private net.dries007.tfc.world.biome.BiomeExtension atollBiome;
    private net.dries007.tfc.world.biome.BiomeExtension stratovolcanoBiome;
    private float rainfall;
    private int oceanFloor, preVolcanicHeight;
    private int topY;
    private boolean karst, mafic;

    public SurfaceBuilderContext(int seaLevel, int height)
    {
        this.seaLevel = seaLevel;
        this.layers = new SurfaceState[height];
        this.customStates = new BlockState[height];
    }

    public void start(NoiseColumn column, double slope, int x, int z, float groundwater, float rainfall, double weight)
    {
        this.column = column;
        this.slope = slope;
        this.groundwater = groundwater;
        this.rainfall = rainfall;
        this.weight = weight;
        this.pos.set(x, 0, z);
        this.shoreRequested = false;
        this.topY = column.topBlockY();
        java.util.Arrays.fill(layers, SurfaceState.RAW);
        java.util.Arrays.fill(customStates, null);
    }

    public int getSeaLevel() { return seaLevel; }
    public void setSlope(double slope) { this.slope = slope; }
    public float baseGroundwater() { return groundwater; }
    public double weight() { return weight; }
    public net.minecraft.core.BlockPos pos() { return pos; }
    public void requestShoreSurface() { shoreRequested = true; }
    public boolean shoreRequested() { return shoreRequested; }
    public void setTuffRingBiome(net.dries007.tfc.world.biome.BiomeExtension biome) { tuffRingBiome = biome; }
    public net.dries007.tfc.world.biome.BiomeExtension tuffRingBiome() { return tuffRingBiome; }
    public void setAtollData(net.dries007.tfc.world.biome.BiomeExtension biome, float rainfall, int floor, int preHeight)
    { this.atollBiome = biome; this.rainfall = rainfall; this.oceanFloor = floor; this.preVolcanicHeight = preHeight; }
    public net.dries007.tfc.world.biome.BiomeExtension atollBiome() { return atollBiome; }
    public float rainfall() { return rainfall; }
    public int oceanFloor() { return oceanFloor; }
    public int getPreVolcanicHeight() { return preVolcanicHeight; }
    public void setStratovolcanoBiome(net.dries007.tfc.world.biome.BiomeExtension biome) { stratovolcanoBiome = biome; }
    public net.dries007.tfc.world.biome.BiomeExtension stratovolcanoBiome() { return stratovolcanoBiome; }
    public int topBlockY() { return topY; }
    public void setRockTraits(boolean karst, boolean mafic) { this.karst = karst; this.mafic = mafic; }
    public boolean karst() { return karst; }
    public boolean mafic() { return mafic; }
    public float groundWater() { return groundwater + rainfall; }
    // NoiseColumn.SOLID is null in 26.4.1. TFC surface builders require actual block states.
    private static final BlockState ROCK = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState();
    public BlockState getBlockState(int y)
    {
        if (y < column.minBlockY() || y > column.maxBlockY()) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        final int i = y - column.minBlockY();
        if (layers[i] == SurfaceState.CUSTOM) return customStates[i];
        return column.isSolid(y) ? ROCK : column.getBlock(y);
    }
    public boolean isDefaultBlock(BlockState state) { return state == ROCK; }
    public void setBlockState(int y, SurfaceState state) { if (y >= column.minBlockY() && y <= column.maxBlockY()) { layers[y - column.minBlockY()] = state; topY = Math.max(topY, y); } }
    public void setBlockState(int y, BlockState state) { if (y >= column.minBlockY() && y <= column.maxBlockY()) { final int i = y - column.minBlockY(); layers[i] = SurfaceState.CUSTOM; customStates[i] = state; if (!state.isAir()) topY = Math.max(topY, y); } }
    public BlockState customState(int y) { return customStates[y - column.minBlockY()]; }
    public SurfaceState layer(int y) { return layers[y - column.minBlockY()]; }

''' + depth + '}\n')

    ice = read('world/surface/builder/IceSheetSurfaceBuilder')
    ice = ice.replace(' implements SurfaceBuilder', '').replace('    @Override\n', '')
    ice = ice.replace('SurfaceBuilderFactory ', 'java.util.function.Function<Seed, IceSheetSurfaceBuilder> ')
    ice = ice.replace('import net.dries007.tfc.world.surface.SurfaceState;', 'import net.dries007.tfc.world.surface.SurfaceBuilderContext.SurfaceState;')
    ice = ice.replace('import net.dries007.tfc.world.surface.SurfaceStates;\n', '').replace('SurfaceStates.', 'SurfaceState.')
    ice = ice.replace('ShoreAndOceanSurfaceBuilder.MOUNTAINS.apply(seed).buildSurface(context, startY, endY);', 'context.requestShoreSurface();')
    emit('world/surface/builder/IceSheetSurfaceBuilder', ice)

    for name in ('ShieldVolcanoSurfaceBuilder', 'IceSheetShieldVolcanoSurfaceBuilder'):
        volcanic = read('world/surface/builder/' + name)
        volcanic = volcanic.replace(' implements SurfaceBuilder', '').replace('    @Override\n', '')
        volcanic = volcanic.replace('SurfaceBuilderFactory ', f'java.util.function.Function<Seed, {name}> ')
        volcanic = volcanic.replace('import net.dries007.tfc.world.surface.SurfaceState;', 'import net.dries007.tfc.world.surface.SurfaceBuilderContext.SurfaceState;')
        volcanic = volcanic.replace('import net.dries007.tfc.world.surface.SurfaceStates;\n', '').replace('SurfaceStates.', 'SurfaceState.')
        volcanic = volcanic.replace('private final SurfaceBuilder baseVolcanoSurfaceBuilder;', 'private final ShieldVolcanoSurfaceBuilder baseVolcanoSurfaceBuilder;')
        volcanic = volcanic.replace('ShoreAndOceanSurfaceBuilder.OLD_SHIELD_VOLCANO.apply(seed).buildSurface(context, startY, endY);', 'context.requestShoreSurface();')
        emit('world/surface/builder/' + name, volcanic)

    tuff = read('world/surface/builder/TuffRingsSurfaceBuilder')
    tuff = re.sub(r'    public static SurfaceBuilderFactory create\(.*?^    }\n', '', tuff, flags=re.M | re.S)
    tuff = tuff.replace(' implements SurfaceBuilder', '').replace('    @Override\n', '')
    tuff = tuff.replace('    private final SurfaceBuilder parent;\n', '').replace('TuffRingsSurfaceBuilder(SurfaceBuilder parent, Seed seed)', 'TuffRingsSurfaceBuilder(Seed seed)').replace('        this.parent = parent;\n', '')
    tuff = tuff.replace('public void buildSurface(SurfaceBuilderContext context, int startY, int endY)', 'public boolean buildSurface(SurfaceBuilderContext context, int startY, int endY)')
    tuff = tuff.replace('                return;\n', '                return true;\n').replace('        parent.buildSurface(context, startY, endY);', '        return false;')
    tuff = tuff.replace('import net.dries007.tfc.world.surface.SurfaceState;', 'import net.dries007.tfc.world.surface.SurfaceBuilderContext.SurfaceState;')
    tuff = tuff.replace('import net.dries007.tfc.world.surface.SurfaceStates;\n', '').replace('SurfaceStates.', 'SurfaceState.')
    emit('world/surface/builder/TuffRingsSurfaceBuilder', tuff)

    atoll = read('world/surface/builder/AtollSurfaceBuilder')
    atoll = re.sub(r'    public static SurfaceBuilderFactory create\(.*?^    }\n', '', atoll, flags=re.M | re.S)
    atoll = atoll.replace(' implements SurfaceBuilder', '').replace('    @Override\n', '')
    atoll = atoll.replace('    private final SurfaceBuilder parent;\n', '').replace('AtollSurfaceBuilder(SurfaceBuilder parent, Seed seed)', 'AtollSurfaceBuilder(Seed seed, long heightSeed)').replace('        this.parent = parent;\n', '')
    atoll = atoll.replace('new OpenSimplex2D(seed.next())', 'new OpenSimplex2D(heightSeed)')
    atoll = atoll.replace('public void buildSurface(SurfaceBuilderContext context, int startY, int endY)', 'public boolean buildSurface(SurfaceBuilderContext context, int startY, int endY)')
    atoll = atoll.replace('                    return;\n', '                    return true;\n').replace('        parent.buildSurface(context, startY, endY);', '        return false;')
    atoll = atoll.replace('import net.dries007.tfc.world.surface.SurfaceState;', 'import net.dries007.tfc.world.surface.SurfaceBuilderContext.SurfaceState;')
    atoll = atoll.replace('import net.dries007.tfc.world.surface.SurfaceStates;\n', '').replace('SurfaceStates.', 'SurfaceState.')
    atoll = atoll.replace('import net.dries007.tfc.common.fluids.TFCFluids;\n', '').replace('import net.minecraft.world.level.material.Fluids;\n', '')
    atoll = atoll.replace('TFCFluids.SALT_WATER.createSourceBlock().getBlock()', 'net.dries007.tfc.RiverWater.SALT_BLOCK')
    atoll = atoll.replace('Fluids.WATER.getSource().defaultFluidState().createLegacyBlock()', 'SurfaceState.FRESH_WATER')
    atoll = atoll.replace('context.chunk().getHeight(Heightmap.Types.OCEAN_FLOOR_WG, context.pos().getX(), context.pos().getZ())', 'context.oceanFloor()')
    emit('world/surface/builder/AtollSurfaceBuilder', atoll)

    badlands = read('world/surface/builder/BadlandsSurfaceBuilder')
    badlands = badlands.replace(' implements SurfaceBuilder', '').replace('    @Override\n', '')
    badlands = re.sub(r'^    public static final SurfaceBuilderFactory .*?;\n', '', badlands, flags=re.M)
    badlands = re.sub(r'^import net\.dries007\.tfc\.(?:common\.blocks\.|world\.settings\.RockSettings|util\.Helpers).*?;\n', '', badlands, flags=re.M)
    badlands = badlands.replace('import net.dries007.tfc.world.surface.SurfaceStates;', 'import net.dries007.tfc.world.surface.SurfaceBuilderContext.SurfaceState;').replace('SurfaceStates.', 'SurfaceState.')
    badlands = badlands.replace('public class BadlandsSurfaceBuilder\n{', '''public class BadlandsSurfaceBuilder
{
    private enum SandBlockType { RED, BROWN, YELLOW, WHITE, BLACK }

    private static void shuffle(BlockState[] array, RandomSource random)
    {
        for (int i = array.length; i > 1; i--)
        {
            final int j = random.nextInt(i);
            final BlockState value = array[i - 1];
            array[i - 1] = array[j];
            array[j] = value;
        }
    }
''')
    badlands = badlands.replace('Helpers.shuffleArray(layers, random);', 'shuffle(layers, random);')
    badlands = re.sub(r'    private static BlockState sand\(SandBlockType color\).*?(?=    private final boolean inverted;)', '''    private static BlockState sand(SandBlockType color)
    {
        return net.dries007.tfc.LFC.block("sand/" + color.name().toLowerCase(java.util.Locale.ROOT)).defaultBlockState();
    }

    private static BlockState sandstone(SandBlockType color)
    {
        return net.dries007.tfc.LFC.block("raw_sandstone/" + color.name().toLowerCase(java.util.Locale.ROOT)).defaultBlockState();
    }

''', badlands, flags=re.S)
    badlands = badlands.replace('rock(Rock.TUFF)', 'net.dries007.tfc.LFC.block("rock/raw/tuff").defaultBlockState()').replace('gravel(Rock.TUFF)', 'net.dries007.tfc.LFC.block("rock/gravel/tuff").defaultBlockState()')
    badlands = badlands.replace('int soilMinDepth, Seed seed)', 'int soilMinDepth, RandomSource random)').replace('        final RandomSource random = seed.fork();\n', '')
    badlands = badlands.replace('''        final RockSettings rock = context.getRock();
        final boolean karst = rock.karst().isPresent() ? rock.karst().get() : false;
        final boolean volcanic = rock.mafic().isPresent() ? rock.mafic().get() : false;''', '''        final boolean karst = context.karst();
        final boolean volcanic = context.mafic();''')
    emit('world/surface/builder/BadlandsSurfaceBuilder', badlands)
