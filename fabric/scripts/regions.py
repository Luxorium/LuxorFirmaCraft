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
            selected.extend(matches if method in ('uniform', 'triangle') else matches[:1])
        code = header + 'package net.dries007.tfc.' + package.replace('/', '.') + ';\n\n'
        code += ''.join('import ' + i + ';\n' for i in imports.split())
        emit(name, code + '\npublic final class ' + clazz + '\n{\n' + '\n\n'.join(selected) + '\n}\n')

    # Avoid importing the incompatible 1.21.1 biome registry and loader-specific Helpers.
    source_subset('util/Helpers', 'net.minecraft.world.level.ChunkPos net.minecraft.util.RandomSource',
                  'packChunkPos diamondAngle hashDouble mix64 uniform triangle')
    source_subset('world/biome/BiomeNoise', '''net.minecraft.util.Mth net.dries007.tfc.world.region.Units
        net.dries007.tfc.world.noise.Cellular2D net.dries007.tfc.world.noise.OpenSimplex2D net.dries007.tfc.world.noise.Noise2D''',
        'continentCellNoise activeHotSpots dormantHotSpots extinctHotSpots ancientHotSpots hotSpotIntensity hotSpotWarp hotSpotAge mapAges plateRegions')
    source_subset('world/layer/TFCLayers', '''java.util.Random net.dries007.tfc.world.Seed net.dries007.tfc.world.region.Region
        net.dries007.tfc.world.region.RegionGenerator net.dries007.tfc.world.region.Units net.dries007.tfc.world.layer.framework.AreaFactory
        net.dries007.tfc.world.layer.framework.TypedAreaFactory''', 'createUniformLayer createOverworldRockLayer')

    for directory, classes in {
        'world': 'Seed',
        'world/noise': 'Noise2D Noise3D OpenSimplex2D OpenSimplex3D Cellular2D Metaballs2D Metaballs3D',
        'world/layer': 'RegionLayer RegionRockLayer SmoothLayer UniformLayer ZoomLayer',
        'world/layer/framework': '''Area AreaSource AreaFactory AreaContext AdjacentTransformLayer SourceLayer TransformLayer
            TypedArea TypedAreaSource TypedAreaFactory TypedSourceLayer''',
        'world/region': '''RegionTask Units Init AnnotateDistanceToCellEdge AnnotateBoundaryTypes AddContinentsAndSetOceanDepths
            FloodFillSmallOceans AddHotspots AnnotateDistanceToOcean AnnotateDistanceToDeepOcean AnnotateBaseLandHeight
            AnnotateDistanceToWestCoast AddMountainsAndBarrierIslands AddIslands AnnotateBiomeAltitude AnnotateClimate ChooseRocks'''
    }.items():
        for clazz in classes.split():
            name = directory + '/' + clazz
            emit(name, (source / (name + '.java')).read_text())

    # End at ChooseRocks. River partitions, karst and biome selection depend on later stages.
    def omit(text, start, end):
        begin = text.index(start)
        return text[:begin] + text[text.index(end, begin):]

    region = (source / 'world/region/Region.java').read_text()
    region = omit(region, '    public void setRivers(', '    public double noise()')
    emit('world/region/Region', re.sub(r'^.*(?:RiverEdge|TFCLayers).*$\n?', '', region, flags=re.M))
    generator = omit(generator, '    public ChunkDataGenerator chunkDataGenerator()', '    /**\n     * @return A double representing')
    generator = omit(generator, '    /**\n     * @return The estimated surface rock', '    public Region.Point getOrCreateRegionPoint(')
    generator = omit(generator, '        ANNOTATE_KARST_SURFACE(', '        ;')
    generator = re.sub(r'^.*(?:chunkdata\.|settings\.(?:RockSettings|Settings);|partitionCache|chunkDataGenerator|Both of these caches).*$\n?', '', generator, flags=re.M)
    generator = generator.replace('    private static double triangle(', '''    public record Settings(float continentalness, boolean finiteContinents, int temperatureScale, float temperatureConstant, int rainfallScale, float rainfallConstant) {}

    private static double triangle(''')
    # One cell contains roughly 9,000 points and covers 12 km. Coalesce cache
    # misses across adjacent worldgen workers without direct-map collisions.
    generator = generator.replace('import net.dries007.tfc.world.FastConcurrentCache;',
                                  'import com.google.common.cache.CacheBuilder;\nimport java.util.concurrent.ConcurrentMap;')
    generator = generator.replace('FastConcurrentCache<Region>', 'ConcurrentMap<Long, Region>')
    generator = generator.replace('{@link FastConcurrentCache}', '{@link ConcurrentMap}')
    generator = generator.replace('new FastConcurrentCache<>(256)', 'CacheBuilder.newBuilder().maximumSize(32).<Long, Region>build().asMap()')
    generator = omit(generator, '        Region entry = cellCache.getIfPresent(', '        return entry;')
    generator = generator.replace('        return entry;', '''        final long key = Helpers.packChunkPos(cellX, cellZ);
        final Region cached = cellCache.get(key);
        return cached != null ? cached : cellCache.computeIfAbsent(key, k -> createRegion(cell, (id, r) -> {}));''')
    emit('world/region/RegionGenerator', generator)

if __name__ == '__main__':
    port_regions(*sys.argv[1:])
