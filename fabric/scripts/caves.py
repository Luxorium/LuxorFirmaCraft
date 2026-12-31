"""Adapt the TFC cave graphs without rewriting their constants or interpolation order."""
import json
import re


def port_caves(read, emit, header, folder):
    # The new sampler API dropped FunctionContext and the noise-wiring visitor.
    # Bind named noises once per world. Only sample at corners of 4 x 8 x 4 cells.
    for kind in ('Spaghetti2D', 'Spaghetti3D'):
        original = read('world/density/' + kind)
        fields = original[original.index('public record '):original.index('    public static final')]
        compute = original[original.index('    @Override\n    public double compute'):original.index('    @Override\n    public void fillArray')]
        code = fields + compute + original[original.index('    private double getRarity'):]
        code = code.replace('double compute(DensityFunction.FunctionContext context)', 'double noise(double x, double y, double z)')
        code = code.replace('DensityFunction.NoiseHolder', 'Noise3D').replace('DensityFunction', 'Noise3D')
        code = code.replace('.compute(context)', '.noise(x, y, z)').replace('.getValue(', '.noise(')
        for axis in 'XYZ':
            code = code.replace('context.block' + axis + '()', axis.lower())
        emit('world/density/' + kind, header + '''package net.dries007.tfc.world.density;

import net.dries007.tfc.world.noise.Noise3D;

''' + code)

    bindings = {}
    steps = []

    def bind(name):
        namespace, key = name.split(':')
        if namespace != 'minecraft' or not re.fullmatch('[a-z0-9_]+', key):
            raise ValueError(name)
        bindings[key] = f'        final Noise3D {key} = net.dries007.tfc.LegacyTerrainNoise.create(parameters, positionalRandomFactory, Noises.{key.upper()});'
        return key

    def expression(node):
        if isinstance(node, (int, float)):
            return str(float(node))
        if node == 'minecraft:y':
            return 'y'
        op = node['type'].removeprefix('minecraft:')
        if op == 'noise':
            sx, sy = node['xz_scale'], node['y_scale']
            return f"{bind(node['noise'])}.noise(x * {sx}, y * {sy}, z * {sx})"
        if op in ('add', 'mul', 'min'):
            a, b = expression(node['argument1']), expression(node['argument2'])
            if op == 'min':
                return f'Math.min({a}, {b})'
            return f"({a} {'+' if op == 'add' else '*'} {b})"
        if op == 'square':
            return f"square({expression(node['argument'])})"
        if op == 'abs':
            return f"Math.abs({expression(node['argument'])})"
        if op == 'clamp':
            return f"Math.clamp({expression(node['input'])}, {node['min']}, {node['max']})"
        if op == 'y_clamped_gradient':
            return f"Mth.clampedMap(y, {node['from_y']}, {node['to_y']}, {node['from_value']}, {node['to_value']})"
        if op == 'cache_once':
            return expression(node['argument'])
        if op == 'range_choice':
            test = expression(node['input'])
            return (f"({test} >= {node['min_inclusive']} && {test} < {node['max_exclusive']} ? "
                    f"{expression(node['when_in_range'])} : {expression(node['when_out_of_range'])})")
        if op in ('tfc:spaghetti2d', 'tfc:spaghetti3d'):
            kind = op[-2:].upper()
            keys = ('rarity', 'thickness', 'elevation') if kind == '2D' else ('rarity', 'thickness')
            args = ['(x, y, z) -> ' + expression(node[k]) for k in keys]
            args.extend(bind(node[k]) for k in (('noise',) if kind == '2D' else ('noise1', 'noise2')))
            steps.append(f"        final Noise3D tunnels{kind} = new Spaghetti{kind}(" + ',\n            '.join(args) + ');')
            return f'tunnels{kind}.noise(x, y, z)'
        raise ValueError(f'Unconverted cave node {op}')

    names = dict(re.findall(r'\b([A-Z_]+) = key\("([a-z_]+)"\)', read('world/density/TFCDensityFunctions')))
    sampler = read('world/noise/NoiseSampler')
    fields = re.findall(r'this\.(\w+) = create\(functions, TFCDensityFunctions\.(\w+)\);', sampler)
    if len(fields) != 5:
        raise ValueError('Unexpected upstream cave pipeline')
    for field, key in fields:
        graph = json.loads((folder / (names[key] + '.json')).read_text())
        steps.append(f'        this.{field} = (x, y, z) -> {expression(graph)};')
    sampler = sampler[:sampler.index('        this.noiseCaves =')] + '\n'.join([*bindings.values(), *steps]) + '\n' + sampler[sampler.index('        this.barrierNoise ='):]
    sampler = sampler[:sampler.index('    private DensityFunction create')] + '    private static double square(double v) { return v * v; }\n}\n'
    sampler = sampler.replace(', HolderGetter<DensityFunction> functions', '').replace('NormalNoise.NoiseParameters', 'NormalNoise')
    sampler = re.sub(r'import .*\.(ResourceKey|DensityFunction|TFCDensityFunctions);\n', '', sampler)
    sampler = sampler.replace('public final DensityFunction', 'public final Noise3D').replace('public final NormalNoise', 'public final Noise3D')
    sampler = sampler.replace('Noises.instantiate(parameters, positionalRandomFactory, Noises.AQUIFER_BARRIER)',
                              'net.dries007.tfc.LegacyTerrainNoise.create(parameters, positionalRandomFactory, Noises.AQUIFER_BARRIER)')
    sampler = sampler.replace('import net.minecraft.core.HolderGetter;', '''import net.minecraft.core.HolderGetter;
import net.minecraft.util.Mth;
import net.dries007.tfc.world.density.Spaghetti2D;
import net.dries007.tfc.world.density.Spaghetti3D;''')
    emit('world/noise/NoiseSampler', sampler)
    emit('world/noise/ChunkNoiseSamplingSettings', read('world/noise/ChunkNoiseSamplingSettings'))

    # getBaseColumn can visit columns in any order. Cache each requested corner
    # column once, keeping the source's X -> Z -> Y interpolation operations.
    tri = read('world/noise/TrilinearInterpolator')
    values = tri[tri.index('    private double noise000'):tri.index('    public TrilinearInterpolator(')]
    interp = tri[tri.index('        noise000 ='):tri.index('    public void swapSlices()')]
    emit('world/noise/TrilinearInterpolator', header + '''package net.dries007.tfc.world.noise;

import net.minecraft.util.Mth;

public final class TrilinearInterpolator
{
    private final ChunkNoiseSamplingSettings settings;
    private final Noise3D function;
    private final double[][][] corners;
''' + values + '''    public TrilinearInterpolator(ChunkNoiseSamplingSettings settings, Noise3D function)
    {
        this.settings = settings;
        this.function = function;
        final int side = settings.cellCountXZ() + 1;
        corners = new double[side][side][];
    }

    private double[] column(int cx, int cz)
    {
        final double[] cached = corners[cx][cz];
        if (cached != null) return cached;
        final int x = (settings.firstCellX() + cx) * settings.cellWidth();
        final int z = (settings.firstCellZ() + cz) * settings.cellWidth();
        final double[] values = new double[settings.cellCountY() + 1];
        for (int i = 0; i < values.length; i++)
            values[i] = function.noise(x, (settings.firstCellY() + i) * settings.cellHeight(), z);
        return corners[cx][cz] = values;
    }

    public void select(int cellX, int cellY, int cellZ, double x, double z)
    {
        final double[] a = column(cellX, cellZ), b = column(cellX, cellZ + 1);
        final double[] c = column(cellX + 1, cellZ), d = column(cellX + 1, cellZ + 1);
        updateCell(a, b, c, d, cellY);
        updateForXZ(x, z);
    }

    private void updateCell(double[] a, double[] b, double[] c, double[] d, int cellY)
    {
''' + interp.replace('slice0[cellZ + 1]', 'b').replace('slice1[cellZ + 1]', 'd')
        .replace('slice0[cellZ]', 'a').replace('slice1[cellZ]', 'c') + '}\n')
