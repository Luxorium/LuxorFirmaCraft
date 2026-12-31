"""Compile TFC's loader-independent region stages from the upstream checkout."""
from pathlib import Path
import re
import sys

def port_regions(upstream, target):
    source = Path(upstream) / 'net/dries007/tfc'
    output = Path(target) / 'net/dries007/tfc/fabric'
    generator = (source / 'world/region/RegionGenerator.java').read_text()
    header = generator[:generator.index('package ')]

    def emit(name, code):
        path = output / (name + '.java')
        path.parent.mkdir(parents=True, exist_ok=True)
        code = code.replace('net.dries007.tfc.', 'net.dries007.tfc.fabric.')
        code = code.replace('import net.dries007.tfc.fabric.world.noise.FastNoiseLite;', 'import net.dries007.tfc.world.noise.FastNoiseLite;')
        if name.startswith('world/noise/') and 'FastNoiseLite' in code:
            code = code.replace('package net.dries007.tfc.fabric.world.noise;', 'package net.dries007.tfc.fabric.world.noise;\n\nimport net.dries007.tfc.world.noise.FastNoiseLite;')
        code = code.replace('Mth.clamp(', 'Math.clamp(')
        code = code.replace('ChunkPos.asLong(', 'ChunkPos.pack(')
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
            if method in ('uniform', 'triangle'):
                pattern = pattern.replace(r'\(', r'\(RandomSource random, ')
            matches = re.findall(pattern, original, re.M | re.S)
            if not matches:
                raise ValueError(f'Upstream method {name}.{method} could not be extracted')
            selected.extend(matches if method in ('uniform', 'triangle', 'lerp') else matches[:1])
        code = header + 'package net.dries007.tfc.' + package.replace('/', '.') + ';\n\n'
        code += ''.join('import ' + i + ';\n' for i in imports.split())
        emit(name, code + '\npublic final class ' + clazz + '\n{\n' + '\n\n'.join(selected) + '\n}\n')

    # Avoid importing the incompatible 1.21.1 biome registry and loader-specific Helpers.
    source_subset('util/Helpers', 'net.minecraft.world.level.ChunkPos net.minecraft.util.RandomSource',
                  'packChunkPos diamondAngle hashDouble mix64 uniform triangle lerp lerp4')
    source_subset('world/biome/BiomeNoise', '''net.minecraft.util.Mth net.dries007.tfc.world.region.Units
        net.dries007.tfc.world.noise.Cellular2D net.dries007.tfc.world.noise.OpenSimplex2D net.dries007.tfc.world.noise.Noise2D''',
        'continentCellNoise activeHotSpots dormantHotSpots extinctHotSpots ancientHotSpots hotSpotIntensity hotSpotWarp hotSpotAge mapAges plateRegions')
    for directory, classes in {
        'world': 'Seed',
        'util': 'IArtist',
        'world/river': 'River MidpointFractal RiverHelpers Flow',
        'world/noise': 'Noise2D Noise3D OpenSimplex2D OpenSimplex3D Cellular2D Metaballs2D Metaballs3D',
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

    # The layer pipeline only requires stable biome identifiers. Retain upstream
    # ID ordering without initializing the old NeoForge biome registry.
    biomes = dict(re.findall(r'BiomeExtension (\w+) = register\("([^"]+)"', read('world/biome/TFCBiomes')))
    layers = read('world/layer/TFCLayers')
    layers = layers.replace('import net.dries007.tfc.world.biome.BiomeExtension;', 'import net.minecraft.resources.Identifier;')
    layers = layers.replace('import net.dries007.tfc.world.biome.TFCBiomes;', 'import net.dries007.tfc.LFC;')
    layers = re.sub(r'idFor\(TFCBiomes\.(\w+)\)', lambda m: 'idFor(LFC.id("' + biomes[m[1]] + '"))', layers)
    emit('world/layer/TFCLayers', layers.replace('BiomeExtension', 'Identifier'))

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
                                LerpFloatLayer baseGroundwater, LerpFloatLayer temperature, ForestType forestType)
{
''' + constants + '''
    public static RegionEnvironment sample(RegionGenerator regionGenerator, ConcurrentArea<ForestType> forestTypeLayer, int blockX, int blockZ)
    {
''' + sample + '''        return new RegionEnvironment(rainfallLayer, rainfallVarianceLayer, baseGroundwaterLayer, temperatureLayer, forestType);
    }

''' + adjust.replace('private float adjustGroundwater', 'private static float adjustGroundwater') + '}\n')

if __name__ == '__main__':
    port_regions(*sys.argv[1:])
