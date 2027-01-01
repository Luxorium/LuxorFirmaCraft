"""Compile TFC's loader-independent region stages from the upstream checkout."""
from pathlib import Path
import re
import sys

from terrain import port_terrain
from caves import port_caves

def port_regions(upstream, target):
    source = Path(upstream) / 'net/dries007/tfc'
    output = Path(target) / 'net/dries007/tfc/fabric'
    generator = (source / 'world/region/RegionGenerator.java').read_text()
    header = generator[:generator.index('package ')]

    sea_level = re.search(r'public static final int SEA_LEVEL_Y = \d+;', (source / 'world/TFCChunkGenerator.java').read_text())[0]

    def emit(name, code):
        code = code.replace('import net.dries007.tfc.world.TFCChunkGenerator;\n', '')
        code = code.replace('TFCChunkGenerator.SEA_LEVEL_Y', 'SEA_LEVEL_Y')
        code = code.replace('import static net.dries007.tfc.world.TFCChunkGenerator.*;',
                            'import static net.dries007.tfc.world.biome.BiomeNoise.SEA_LEVEL_Y;')
        if name == 'world/biome/BiomeNoise':
            code = code.replace('import static net.dries007.tfc.world.biome.BiomeNoise.SEA_LEVEL_Y;', '')
            code = code.replace('public final class BiomeNoise\n{', 'public final class BiomeNoise\n{\n    ' + sea_level)
        path = output / (name + '.java')
        path.parent.mkdir(parents=True, exist_ok=True)
        code = code.replace('net.dries007.tfc.', 'net.dries007.tfc.fabric.')
        code = code.replace('import net.dries007.tfc.fabric.world.noise.FastNoiseLite;', 'import net.dries007.tfc.world.noise.FastNoiseLite;')
        if name.startswith('world/noise/') and 'FastNoiseLite' in code:
            code = code.replace('package net.dries007.tfc.fabric.world.noise;', 'package net.dries007.tfc.fabric.world.noise;\n\nimport net.dries007.tfc.world.noise.FastNoiseLite;')
        code = code.replace('Mth.clamp(', 'net.dries007.tfc.fabric.LegacyWorldgenMath.clamp(')
        # 1.21 used (start, end, delta). 26.4 uses (delta, start, end).
        code = code.replace('Mth.clampedLerp(rawNoise(y), noiseIn, distFac)',
                            'Mth.clampedLerp(distFac, rawNoise(y), noiseIn)')
        code = code.replace('ChunkPos.asLong(', 'ChunkPos.pack(')
        if name in ('world/river/River', 'world/river/Flow'):
            # River geometry must retain 1.21's float-table trigonometry: the
            # newer Mth functions round differently and change biome selection.
            code = code.replace('Mth.sin(', 'net.dries007.tfc.fabric.LegacyWorldgenMath.sin(')
            code = code.replace('Mth.cos(', 'net.dries007.tfc.fabric.LegacyWorldgenMath.cos(')
        if name == 'world/biome/BiomeNoise':
            # Cellular2D.noise() samples and returns cell().noise(). The warp
            # already needs that same cell for its distances.
            code = code.replace('            final Cellular2D.Cell cell = warpCells.cell(x, z);\n', '')
            code = code.replace('final double ux = warpCells.noise(x, z);',
                                'final Cellular2D.Cell cell = warpCells.cell(x, z);\n            final double ux = cell.noise();')
        if name == 'world/noise/Cellular2D':
            code = code.replace('                double newAngle = Helpers.diamondAngle(newDistanceX, newDistanceY);\n', '')
            code = code.replace('angle0 = newAngle;', 'angle0 = Helpers.diamondAngle(newDistanceX, newDistanceY);')
        path.write_text(code)

    def source_subset(name, imports, methods):
        original = (source / (name + '.java')).read_text()
        package, _, clazz = name.rpartition('/')
        selected = []
        for method in methods.split():
            pattern = rf'^    public static [^\n]+ {method}\(.*?^    }}'
            if method == 'uniform':
                pattern = pattern.replace(r'\(', r'\(RandomSource random, ')
            matches = re.findall(pattern, original, re.M | re.S)
            if not matches:
                raise ValueError(f'Upstream method {name}.{method} could not be extracted')
            selected.extend(matches if method in ('uniform', 'triangle', 'lerp') else matches[:1])
        code = header + 'package net.dries007.tfc.' + package.replace('/', '.') + ';\n\n'
        code += ''.join('import ' + i + ';\n' for i in imports.split())
        emit(name, code + '\npublic final class ' + clazz + '\n{\n' + '\n\n'.join(selected) + '\n}\n')

    # Avoid importing the incompatible 1.21.1 biome registry and loader-specific Helpers.
    source_subset('util/Helpers', 'net.minecraft.world.level.ChunkPos net.minecraft.util.RandomSource net.minecraft.util.Mth net.minecraft.world.level.block.Block net.minecraft.world.level.block.state.BlockState',
                  'isBlock packChunkPos diamondAngle hyperbolicSection hashDouble mix64 uniform triangle lerp lerp4')
    for directory, classes in {
        'world': 'Seed ChunkBiomeSampler Sampler ChunkHeightFiller',
        'world/biome': 'AquiferLookahead BiomeBlendType BiomeNoise',
        'world/shore': 'ShoreBlendType ShoreNoise ShoreNoiseSampler',
        'util': 'IArtist',
        'world/volcano': 'CenteredFeatureNoise CenteredFeatureBlendType CenteredFeatureNoiseSampler',
        'world/river': 'RiverInfo RiverNoise RiverBlendType RiverNoiseSampler River MidpointFractal RiverHelpers Flow',
        'world/noise': 'Kernel Noise2D Noise3D OpenSimplex2D OpenSimplex3D Cellular1D Cellular2D Cellular3D Metaballs2D Metaballs3D',
        'world/layer': 'RegionLayer RegionRockLayer SmoothLayer UniformLayer ZoomLayer ForestInitLayer ForestEdgeLayer ForestRandomizeLayer ForestRandomizeSmallLayer RegionBiomeLayer RegionEdgeBiomeLayer ShoreAndRiverLayer MoreShoresLayer IceSheetEdgeLayer',
        'world/layer/framework': '''Area AreaSource AreaFactory AreaContext ConcurrentArea CenterTransformLayer AdjacentTransformLayer SourceLayer TransformLayer
            TypedArea TypedAreaSource TypedAreaFactory TypedSourceLayer''',
        'world/region': '''RegionTask Units Init AnnotateDistanceToCellEdge AnnotateBoundaryTypes AddContinentsAndSetOceanDepths
            FloodFillSmallOceans AddHotspots AnnotateDistanceToOcean AnnotateDistanceToDeepOcean AnnotateBaseLandHeight
            AnnotateDistanceToWestCoast AddMountainsAndBarrierIslands AddIslands AnnotateBiomeAltitude AnnotateClimate ChooseRocks Region RegionPartition RiverEdge ChooseBiomes AddRiversAndLakes'''
    }.items():
        for clazz in classes.split():
            name = directory + '/' + clazz
            emit(name, (source / (name + '.java')).read_text())

    def omit(text, start, end):
        begin = text.index(start)
        return text[:begin] + text[text.index(end, begin):]

    def read(name):
        return (source / (name + '.java')).read_text()

    port_caves(read, emit, header, Path(upstream).parent.parent / 'generated/resources/data/tfc/worldgen/density_function')
    port_terrain(read, emit, header)

    variant = read('world/volcano/VolcanoVariant')
    emit('world/volcano/VolcanoVariant', variant)
    variants = read('world/volcano/VolcanoVariants')
    variants = re.sub(r'^import net\.dries007\.tfc\.common\..*\n', '', variants, flags=re.M)
    variants = variants.replace('import net.dries007.tfc.world.surface.SurfaceState;', 'import net.dries007.tfc.world.surface.SurfaceBuilderContext.SurfaceState;')
    variants = variants.replace('import net.dries007.tfc.world.surface.SurfaceStates;\n', '').replace('SurfaceStates.', 'SurfaceState.')
    variants = variants.replace('Fluids.LAVA.getSource().defaultFluidState().createLegacyBlock()', 'net.minecraft.world.level.block.Blocks.LAVA.defaultBlockState()')
    variants = variants.replace('Fluids.WATER.getSource().defaultFluidState().createLegacyBlock()', 'net.minecraft.world.level.block.Blocks.WATER.defaultBlockState()')
    variants = variants.replace('TFCFluids.SPRING_WATER.getSource().defaultFluidState().createLegacyBlock()', 'net.dries007.tfc.LFC.block("fluid/spring_water").defaultBlockState()')
    variants = variants.replace('Rock.BlockType blockType', 'boolean raw').replace('Rock.BlockType.RAW', 'true').replace('Rock.BlockType.GRAVEL', 'false')
    for name in ('TUFF', 'BASALT'):
        variants = variants.replace(f'TFCBlocks.ROCK_BLOCKS.get(Rock.{name}).get(blockType).get().defaultBlockState()',
                                    f'net.dries007.tfc.LFC.block("rock/" + (raw ? "raw/" : "gravel/") + "{name.lower()}").defaultBlockState()')
    variants = variants.replace('final Rock rock = rockTypeNoise > 0.67 ? Rock.ANDESITE : rockTypeNoise > 0.33 ? Rock.DACITE : Rock.RHYOLITE;',
                                'final String rock = rockTypeNoise > 0.67 ? "andesite" : rockTypeNoise > 0.33 ? "dacite" : "rhyolite";')
    variants = variants.replace('TFCBlocks.ROCK_BLOCKS.get(rock).get(blockType).get().defaultBlockState()',
                                'net.dries007.tfc.LFC.block("rock/" + (raw ? "raw/" : "gravel/") + rock).defaultBlockState()')
    emit('world/volcano/VolcanoVariants', variants)

    # Bind the original biome keys to Fabric's dynamic registry. Keep the layer
    # order and the river exceptions defined by the upstream biome builders.
    biomes = re.findall(r'BiomeExtension (\w+) = register\("([^"]+)"(.*?);', read('world/biome/TFCBiomes'))
    names = {path for _, path, _ in biomes}
    data = source.parents[3] / 'resources/data/tfc/worldgen/biome'
    if len(names) != len(biomes) or names != {file.stem for file in data.glob('*.json')}:
        raise ValueError('Upstream biome declarations and biome files disagree')
    surface_cases = []
    surface_seeds = []
    for _, path, declaration in biomes:
        surface = re.search(r'\.surface\((\w+\.\w+)\)', declaration)
        if surface:
            surface_cases.append(f'            case "{path}" -> "{surface.group(1)}";')
            kind = surface.group(1)
            if kind in ('LowlandsSurfaceBuilder.INSTANCE', 'GrassyDunesSurfaceBuilder.INSTANCE'):
                surface_seeds.append(f'        result.put("{path}", seed.next());')
            elif kind.startswith('BadlandsSurfaceBuilder.'):
                surface_seeds.append(f'        result.put("badlands-first:{path}", seed.next()); result.put("badlands-second:{path}", seed.next());')
            # Every biome wraps its builder in atoll and tuya builders, each of
            # which consumes one seed during SurfaceManager construction.
            surface_seeds.append(f'        result.put("atoll:{path}", seed.next()); seed.next();')
    emit('world/surface/SurfaceTypes', header + '''package net.dries007.tfc.world.surface;

import net.dries007.tfc.world.biome.BiomeExtension;
import net.dries007.tfc.world.Seed;

public final class SurfaceTypes
{
    public static String of(BiomeExtension biome)
    {
        return switch (biome.key().identifier().getPath()) {
''' + '\n'.join(surface_cases) + '''
            default -> "NormalSurfaceBuilder.INSTANCE";
        };
    }

    public static java.util.Map<String, Long> noiseSeeds(long worldSeed)
    {
        final Seed seed = Seed.of(worldSeed);
        // RegionGenerator, chunk data, biome layer and cave sampler consume
        // 17, 5, 11 and 1 seeds respectively before SurfaceManager starts.
        for (int i = 0; i < 34; i++) seed.next();
        final java.util.Map<String, Long> result = new java.util.HashMap<>();
''' + '\n'.join(surface_seeds) + '''
        return java.util.Map.copyOf(result);
    }
}
''')
    # Keep upstream noise and biome builders. Only surface material assignment
    # and the legacy placed-feature cache depend on the old terrain pipeline.
    sampler = read('world/BiomeNoiseSampler')
    sampler = omit(sampler, '    /**\n     * This is called once, before', '    /**\n     * This is called once before')
    sampler = re.sub(r'^import (?!net.dries007.tfc.world.noise.Noise2D;).*\n', '', sampler, flags=re.M)
    emit('world/BiomeNoiseSampler', sampler)
    builder = read('world/biome/BiomeBuilder')
    builder = omit(builder, '    public BiomeBuilder surface(', '    public BiomeBuilder carving(')
    builder = builder.replace('noiseFactory, surfaceBuilderFactory,', 'noiseFactory,')
    builder = re.sub(r'^.*(?:surface\.builder\.|surfaceBuilderFactory).*\n', '', builder, flags=re.M)
    emit('world/biome/BiomeBuilder', builder)
    definition = read('world/biome/BiomeExtension')
    definition = definition[:definition.index('    public SurfaceBuilder createSurfaceBuilder')] + '}\n'
    definition = definition.replace('SurfaceBuilderFactory surfaceBuilderFactory, ', '')
    definition = re.sub(r'^.*(?:surface\.builder\.|surfaceBuilderFactory|PlacedFeature|prevBiome).*\n', '', definition, flags=re.M)
    definition = re.sub(r'^import .*\.(?:List|Set|Collectors|Holder|HolderSet);\n', '', definition, flags=re.M)
    emit('world/biome/BiomeExtension', definition)
    original = read('world/biome/TFCBiomes')
    declarations = original[original.index('    // Aquatic biomes'):original.index('    public static BiomeExtension getExtensionOrThrow')]
    declarations = re.sub(r'\.surface\(\w+\.\w+\)', '', declarations)
    emit('world/biome/TFCBiomes', header + '''package net.dries007.tfc.world.biome;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.registry.FabricRegistryBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.dries007.tfc.LFC;
import net.dries007.tfc.world.river.RiverBlendType;
import net.dries007.tfc.world.shore.ShoreBlendType;

import static net.dries007.tfc.world.biome.BiomeBuilder.*;

public final class TFCBiomes
{
    private static final List<BiomeExtension> ENTRIES = new ArrayList<>();
    public static final List<BiomeExtension> REGISTRY = java.util.Collections.unmodifiableList(ENTRIES);
    public static final ResourceKey<Registry<BiomeExtension>> KEY = ResourceKey.createRegistryKey(LFC.id("biome_extension"));

    private static final class RegistryHolder
    {
        private static final Registry<BiomeExtension> EXTENSIONS = create();
        private static Registry<BiomeExtension> create()
        {
            final Registry<BiomeExtension> registry = FabricRegistryBuilder.create(KEY).buildAndRegister();
            for (BiomeExtension extension : REGISTRY)
                Registry.register(registry, extension.key().identifier(), extension);
            return registry;
        }
    }

    /** Register the non-synced extension registry during mod initialization. */
    public static void bootstrap() { extensions(); }
    public static Registry<BiomeExtension> extensions() { return RegistryHolder.EXTENSIONS; }

''' + declarations + '''    private static BiomeExtension register(String name, BiomeBuilder builder)
    {
        final BiomeExtension extension = builder.build(ResourceKey.create(Registries.BIOME, LFC.id(name)));
        ENTRIES.add(extension);
        return extension;
    }
}
''')
    emit('world/layer/TFCLayers', read('world/layer/TFCLayers'))
    extension = read('world/biome/BiomeSourceExtension')
    extension = omit(extension, '    /**\n     * Optimized version', '    default BlockPos findSpawnBiome')
    extension = re.sub(r'^import .*?(?:TerraFirmaCraft|settings.Settings|Predicate|Climate);\n', '', extension, flags=re.M)
    extension = omit(extension, '    /**\n     * Specialized variant', '    default Holder<Biome> getBiome(')
    extension = extension.replace('TerraFirmaCraft.LOGGER', 'net.dries007.tfc.LFC.LOGGER')
    extension = extension.replace('    default BlockPos findSpawnBiome(Settings settings,', '''    record SpawnSettings(int spawnDistance, int spawnCenterX, int spawnCenterZ) {}

    default BlockPos findSpawnBiome(SpawnSettings settings,''')
    # Each successive square revisits much of the same lattice. Retain the
    # original reservoir sampling order but look up each biome only once.
    extension = extension.replace('        BlockPos found = null;', '''        final int width = 1 + 2 * maxRadius / step;
        final byte[] spawnable = new byte[width * width];
        BlockPos found = null;''')
    extension = extension.replace('''                    final BiomeExtension biome = getBiomeExtensionNoRiver(quartX, quartZ);
                    if (biome.isSpawnable())''', '''                    final int index = (dx + maxRadius) / step * width + (dz + maxRadius) / step;
                    if (spawnable[index] == 0)
                        spawnable[index] = (byte) (getBiomeExtensionNoRiver(quartX, quartZ).isSpawnable() ? 1 : -1);
                    if (spawnable[index] > 0)''')
    emit('world/biome/BiomeSourceExtension', extension)
    provider = read('world/biome/RegionBiomeSource')
    provider = provider.replace('import org.jetbrains.annotations.Nullable;', 'import net.minecraft.world.level.biome.NoiseBiomeResolver;')
    provider = provider[:provider.index('    @Override\n    public Holder<Biome> getNoiseBiome(')] + '''    @Override
    public NoiseBiomeResolver createResolver(Climate.Sampler sampler)
    {
        return (x, y, z) -> getBiome(x, z);
    }

    @Override
    public NoiseBiomeResolver createResolverForChunk(Climate.Sampler sampler, int x, int y, int z, int width, int height, int depth)
    {
        // Region biomes are two-dimensional. Sample once per quart column.
        @SuppressWarnings("unchecked")
        final Holder<Biome>[] columns = (Holder<Biome>[]) new Holder<?>[width * depth];
        for (int dz = 0; dz < depth; dz++)
            for (int dx = 0; dx < width; dx++)
                columns[dz * width + dx] = getBiome(x + dx, z + dz);
        return (qx, qy, qz) -> {
            final int dx = qx - x;
            final int dz = qz - z;
            return dx >= 0 && dx < width && dz >= 0 && dz < depth ? columns[dz * width + dx] : getBiome(qx, qz);
        };
    }
}
'''
    emit('world/biome/RegionBiomeSource', provider)

    karst = read('world/region/KarstSurfaceRocks').replace('import net.dries007.tfc.world.settings.RockSettings;', '')
    karst = karst.replace('            final RockSettings surfaceRock = regionGenerator.getSurfaceRock(point);\n', '')
    karst = karst.replace('surfaceRock.karst().isPresent() ? surfaceRock.karst().get() : false',
                          'regionGenerator.isSurfaceRockKarst(point.rock)')
    emit('world/region/KarstSurfaceRocks', karst)
    generator = omit(generator, '    public ChunkDataGenerator chunkDataGenerator()', '    /**\n     * @return A double representing')
    generator = omit(generator, '    /**\n     * @return The estimated surface rock', '    public RegionPartition.Point getOrCreatePartitionPoint(')
    generator = re.sub(r'^.*(?:chunkdata\.|settings\.(?:RockSettings|Settings);|chunkDataGenerator).*$\n?', '', generator, flags=re.M)
    generator = generator.replace('    private static double triangle(', '''    public record Settings(float continentalness, boolean finiteContinents, int temperatureScale, float temperatureConstant, int rainfallScale, float rainfallConstant, java.util.function.IntPredicate karst) {}

    boolean isSurfaceRockKarst(int rock)
    {
        return settings.karst().test(rock);
    }

    private static double triangle(''')
    # Adjacent workers often request the same region and partition concurrently.
    generator = generator.replace('import net.dries007.tfc.world.FastConcurrentCache;',
                                  'import com.google.common.cache.CacheBuilder;\nimport java.util.concurrent.ConcurrentMap;')
    for key, typ, bound in [('partition', 'RegionPartition', 16), ('cell', 'Region', 32)]:
        generator = generator.replace('FastConcurrentCache<' + typ + '>', 'ConcurrentMap<Long, ' + typ + '>')
        generator = generator.replace('this.' + key + 'Cache = new FastConcurrentCache<>(256)',
                                      f'this.{key}Cache = CacheBuilder.newBuilder().maximumSize({bound}).<Long, {typ}>build().asMap()')
        start = generator.index('        ' + typ + ' entry = ' + key + 'Cache.getIfPresent(')
        end = generator.index('        return entry;', start) + len('        return entry;')
        create = 'createRegion(cell, (id, r) -> {})' if key == 'cell' else 'createPartition(cellX, cellZ)'
        generator = generator[:start] + f'''        final long key = Helpers.packChunkPos(cellX, cellZ);
        final {typ} cached = {key}Cache.get(key);
        return cached != null ? cached : {key}Cache.computeIfAbsent(key, k -> {create});''' + generator[end:]
    emit('world/region/RegionGenerator', generator.replace('{@link FastConcurrentCache}', '{@link ConcurrentMap}'))

    lerp = read('world/chunkdata/LerpFloatLayer')
    emit('world/chunkdata/LerpFloatLayer', re.sub(r'nbt.getFloat\("(\d\d)"\)', r'nbt.getFloatOr("\1", 0f)', lerp))
    # Keep the upstream chunk interpolation, river influence, and forest stages.
    chunk = read('world/chunkdata/RegionChunkDataGenerator')
    constants = chunk[chunk.index('    private static final int MIN_RIVER_WIDTH'):chunk.index('    private final RegionGenerator')]
    sample = chunk[chunk.index('        final int gridX = Units.blockToGrid(blockX)'):chunk.index('        data.generatePartial(')]
    adjust = chunk[chunk.index('    private float adjustGroundwaterNearRiver'):chunk.index('    @Override\n    public RockSettings generateRock')]
    emit('world/chunkdata/RegionEnvironment', header + '''package net.dries007.tfc.world.chunkdata;

import net.minecraft.util.Mth;
import net.dries007.tfc.world.layer.framework.ConcurrentArea;
import net.dries007.tfc.world.region.Region;
import net.dries007.tfc.world.region.RegionGenerator;
import net.dries007.tfc.world.region.RiverEdge;
import net.dries007.tfc.world.region.Units;
import net.dries007.tfc.world.river.MidpointFractal;

public record RegionEnvironment(LerpFloatLayer rainfall, LerpFloatLayer rainfallVariance,
                                LerpFloatLayer baseGroundwater, LerpFloatLayer temperature, ForestType forestType, LerpFloatLayer divergence)
{
''' + constants + '''
    public static RegionEnvironment sample(RegionGenerator regionGenerator, ConcurrentArea<ForestType> forestTypeLayer, int blockX, int blockZ)
    {
''' + sample + '''        final LerpFloatLayer divergence = new LerpFloatLayer(point00.divergence, point01.divergence, point10.divergence, point11.divergence);
        return new RegionEnvironment(rainfallLayer, rainfallVarianceLayer, baseGroundwaterLayer, temperatureLayer, forestType,
            divergence.scaled(deltaX, deltaZ, dG));
    }

''' + adjust.replace('private float adjustGroundwater', 'private static float adjustGroundwater') + '}\n')

if __name__ == '__main__':
    port_regions(*sys.argv[1:])
