"""Adapt TFC's forest, tree template and soil disc logic and package the original data."""
from functools import lru_cache
import json
import re
from pathlib import Path
import shutil
import sys

from stone import loot_node

FABRIC = Path(__file__).resolve().parents[1]
MAIN = FABRIC.parent / 'src/main/resources'
WORLD = MAIN / 'data/tfc/worldgen'
TAGS = MAIN / 'data/tfc/tags/worldgen'
ASSETS = MAIN / 'assets/tfc'


def read(path):
    return json.loads(path.read_text())


def store(path, value):
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_text(json.dumps(value, separators=(',', ':')))


@lru_cache(None)
def features(tag):
    if not tag.startswith('#tfc:'):
        return {tag}
    path = TAGS / 'placed_feature' / (tag[5:] + '.json')
    return set().union(*(features(item) for item in read(path)['values'])) if path.exists() else set()


def biome_features(old):
    relevant = set().union(*(features(old['features'][i]) for i in (2, 8, 9)))
    groups = [[] for _ in range(10)]
    groups[7].append('tfc:geology')
    for feature in ('clay_disc_with_indicator', 'water_clay_disc_with_indicator', 'forest', 'dead_forest',
                    'mangrove_forest', 'sticks_forest_patch', 'sticks_shore_patch', 'surface_grasses'):
        if 'tfc:' + feature in relevant:
            groups[2 if 'clay' in feature else 9].append('tfc:' + feature)
    if any(key.startswith('tfc:plant/wild_crop/') for key in relevant):
        groups[9].append('tfc:wild_crops')
    return groups


def generate(output):
    data = output / 'data/tfc'
    blocks, no_items, items = set(), {'groundcover/stick'}, set()
    tags = {}

    def tag(path, names):
        tags.setdefault(path, []).extend(names)

    def block(path):
        blocks.add(path)
        table = Path('loot_table/blocks/' + path + '.json')
        loot = loot_node(read(MAIN / 'data/tfc' / table))
        loot['random_sequence'] = 'tfc:blocks/' + path
        store(data / table, loot)

    def wood(kind):
        return ['tfc:wood/' + kind + '/' + name for name in species]

    def configured(key):
        return read(WORLD / 'configured_feature' / (key + '.json'))['config']

    def placement(key):
        return {part['type'].split(':')[-1]: part for part in read(WORLD / 'placed_feature' / (key + '.json'))['placement']}

    species = sorted(path.stem for path in (ASSETS / 'blockstates/wood/log').glob('*.json'))
    atlas = read(MAIN / 'assets/minecraft/atlases/blocks.json')
    palette = next(s for s in atlas['sources'] if 'tfc:item/wood/twig' in s.get('textures', []))
    palette['textures'] = ['tfc:item/wood/twig', 'tfc:item/wood/lumber', 'tfc:item/wood/chest_minecart_cover', 'tfc:item/wood/water_wheel']
    # The palette loader now resolves IDs under textures/palettes, separate from base sprites.
    def copy_palette(key):
        path = key.removeprefix('tfc:color_palettes/')
        target = output / 'assets/tfc/textures/palettes' / (path + '.png')
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / 'textures/color_palettes' / (path + '.png'), target)
        return 'tfc:' + path

    palette['palette_key'] = copy_palette(palette['palette_key'])
    palette['permutations'] = {name: copy_palette(key) for name, key in palette['permutations'].items()}
    store(output / 'assets/minecraft/atlases/items.json', {'sources': [palette]})
    for texture in palette['textures']:
        relative = Path('textures') / (texture[4:] + '.png')
        target = output / 'assets/tfc' / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / relative, target)
    block('groundcover/stick')
    for name in species:
        for kind in ('log', 'wood', 'stripped_log', 'stripped_wood', 'leaves', 'twig', 'sapling', 'planks'):
            block('wood/' + kind + '/' + name)
        for suffix in ('_stairs', '_slab'):
            block('wood/planks/' + name + suffix)
        items.add('wood/lumber/' + name)
        tag('tfc/item/' + name + '_logs', ['tfc:wood/' + part + '/' + name for part in ('log', 'wood', 'stripped_log', 'stripped_wood')])
    # In vanilla presets use matching species fuel data without changing TFC crafting tags.
    for name, equivalents in {'acacia': ['acacia'], 'birch': ['birch'], 'aspen': ['poplar'],
                              'mangrove': ['mangrove'], 'spruce': ['spruce'],
                              'oak': ['oak', 'dark_oak', 'pale_oak']}.items():
        tag('tfc/item/definitions/fuel/' + name + '_logs', ['#minecraft:' + key + '_logs' for key in equivalents])
    logs = wood('log') + wood('wood') + wood('stripped_log') + wood('stripped_wood')
    for registry in ('item', 'block'):
        for category, values in [('logs_that_burn', logs), ('leaves', wood('leaves')), ('saplings', wood('sapling')),
                                 ('planks', wood('planks')), ('wooden_stairs', [key + '_stairs' for key in wood('planks')]),
                                 ('wooden_slabs', [key + '_slab' for key in wood('planks')])]:
            tag('minecraft/' + registry + '/' + category, values)
    tag('minecraft/block/mineable/axe', logs + wood('planks'))
    tag('c/item/rods/wooden', ['minecraft:stick'] + wood('twig'))
    tag('c/item/tools/shear', ['minecraft:shears'])
    tag('tfc/item/tools/sharp', ['#c:tools/knife', '#minecraft:hoes'])
    tag('tfc/item/twigs', wood('twig'))
    tag('tfc/item/lumber', wood('lumber'))

    generated = FABRIC.parent / 'src/generated/resources/data/tfc'
    tag('tfc/item/inefficient_logging_axes', read(generated / 'tags/item/inefficient_logging_axes.json')['values'])
    for part in ('planks', 'wood'):
        for path in sorted((generated / 'recipe/crafting/wood' / part).glob('*.json')):
            recipe = read(path)
            if recipe['result']['id'][4:] not in blocks:
                continue
            recipe['key'] = {key: value['item'] for key, value in recipe['key'].items()}
            store(data / path.relative_to(generated), recipe)
    sawing = {}
    for path in sorted((generated / 'recipe/crafting/wood/lumber').glob('*.json')):
        recipe = read(path)
        material = recipe['ingredients'][1]
        inputs = [material['item']] if 'item' in material else read(generated / 'tags/item' / (material['tag'][4:] + '.json'))['values']
        for key in inputs:
            if key[4:] in blocks:
                sawing[key[4:]] = recipe['result']
    store(data / 'recipe/wood/sawing.json', {'type': 'tfc:sawing'})
    store(output / 'tfc/geology/sawing.json', sawing)
    forest = {}
    for key in ('forest', 'dead_forest', 'mangrove_forest'):
        entries = read(TAGS / 'configured_feature' / (configured(key)['entries'][5:] + '.json'))['values']
        forest[key] = [configured(entry[4:]) for entry in entries]
    trees = {'tfc:tree/' + p.stem: read(p)['config'] for p in sorted((WORLD / 'configured_feature/tree').glob('*.json'))
             if read(p)['type'] in ('tfc:random_tree', 'tfc:overlay_tree', 'tfc:stacked_tree')}
    shutil.copytree(MAIN / 'data/tfc/structure', data / 'structure', dirs_exist_ok=True)

    patches = {}
    for group, selection in [('surface_grasses', 'surface_grasses'), ('wild_crops', 'crops'),
                             ('clay_indicators', 'clay_indicators'),
                             ('sticks_shore_patch', None), ('sticks_forest_patch', None)]:
        patches[group] = []
        entries = read(TAGS / 'placed_feature/feature' / (selection + '.json'))['values'] if selection else ['tfc:' + group]
        for ref in entries:
            key = ref[4:]
            placed = placement(key)
            config = configured(key)
            path = key.removesuffix('_patch')
            tall = False
            if group == 'wild_crops':
                path = path.removeprefix('plant/')
                variants = read(ASSETS / 'blockstates' / (path + '.json')).get('variants', {})
                tall = 'part=top,mature=true' in variants
                if not tall and 'mature=true' not in variants:
                    continue
                block(path)
                no_items.add(path)
                name = path.split('/')[1]
                items.add('seeds/' + name)
                if name in ('canola', 'alfalfa', 'jute', 'papyrus'):
                    items.add(name)
            elif group in ('surface_grasses', 'clay_indicators'):
                block(path)
            else:
                path = 'groundcover/stick'
            patches[group].append(dict(block=path, tall=tall, tries=config['tries'], spread=config['xz_spread'],
                                       chance=placed.get('rarity_filter', {}).get('chance', 1), climate=placed.get('climate', {})))
    discs = {}
    for key in ('clay_disc', 'water_clay_disc'):
        placed = placement(key + '_with_indicator')
        cfg = configured(key)
        discs[key + '_with_indicator'] = dict(min=cfg['min_radius'], max=cfg['max_radius'], height=cfg['height'],
                                             integrity=cfg.get('integrity', 1), chance=placed['rarity_filter']['chance'],
                                             climate=placed.get('climate', {}), water=placed.get('near_fluid', {}).get('radius', 0))
    store(output / 'tfc/geology/vegetation.json', dict(wood=species, trees=trees, forests=forest, patches=patches, discs=discs))
    for key in [*forest, *patches, *discs]:
        store(data / 'worldgen/feature' / (key + '.json'), {'type': 'tfc:vegetation', 'group': key})
        store(data / 'worldgen/placed_feature' / (key + '.json'), {'feature': 'tfc:' + key, 'placement': []})
    for path, values in tags.items():
        ns, kind, name = path.split('/', 2)
        target = output / 'data' / ns / 'tags' / kind / (name + '.json')
        old = read(target)['values'] if target.exists() else []
        store(target, {'values': old + [v for v in values if v not in old]})
    for name, paths in [('vegetation', items), ('vegetation-block', blocks), ('vegetation-no-item', no_items)]:
        (FABRIC / 'build' / (name + '-ids.txt')).write_text('\n'.join(sorted(paths)) + '\n')
    print(f"{len(species)} wood species, {len(trees)} tree configs, {len(patches['wild_crops'])} wild crops")


def port_sources(source, output):
    src = Path(source) / 'net/dries007/tfc'
    out = Path(output) / 'net/dries007/tfc/fabric'
    (out / 'mixin').mkdir(parents=True, exist_ok=True)

    def text(name):
        return (src / (name + '.java')).read_text()

    def method(source, signature):
        start = source.index('    ' + signature)
        return source[start:source.index('\n    }', start) + 6]

    accessor = text('mixin/accessor/StructureTemplateAccessor')
    (out / 'mixin/StructureTemplateAccessor.java').write_text(accessor.replace('tfc.mixin.accessor', 'tfc.fabric.mixin'))
    axe = text('util/AxeLoggingHelper').replace('package net.dries007.tfc.util;', 'package net.dries007.tfc.fabric;')
    for name in ['TFCTags', 'blocks.TFCBlockStateProperties']:
        axe = axe.replace(f'import net.dries007.tfc.common.{name};\n', '')
    axe = axe.replace('TFCBlockStateProperties.BRANCH_DIRECTION', 'Wood.BRANCH')
    axe = axe.replace('Helpers.isItem(stack, ItemTags.AXES)', 'stack.is(ItemTags.AXES)')
    axe = axe.replace('Helpers.isItem(stack, TFCTags.Items.INEFFICIENT_LOGGING_AXES)', 'stack.is(Wood.INEFFICIENT)')
    axe = axe.replace('Helpers.isBlock(state.getBlock(), TFCTags.Blocks.LOGS_THAT_LOG) && ', '')
    axe = axe.replace('Helpers.damageItem(axe, player, InteractionHand.MAIN_HAND);', 'axe.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);')
    # Fabric AFTER already removed and charged durability for the initial log.
    axe = axe.replace('            level.destroyBlock(log,', '            if (log.equals(pos)) continue;\n            level.destroyBlock(log,')
    (out / 'AxeLoggingHelper.java').write_text(axe)
    tree = text('world/feature/tree/TreeHelpers')
    code = tree[:tree.index('import net.dries007.tfc.common.TFCTags;')].replace('tfc.world.feature.tree', 'tfc.fabric')
    code += '''import net.dries007.tfc.common.blocks.wood.BranchDirection;
import net.dries007.tfc.fabric.mixin.StructureTemplateAccessor;

'''
    code += tree[tree.index('public final class TreeHelpers'):tree.index('    public static boolean isValidLocation')]
    code += '''    record TrunkConfig(BlockState state, int minHeight, int maxHeight, boolean wide)
    {
    ''' + method(text('world/feature/tree/TrunkConfig'), 'public int getHeight').replace('\n', '\n    ') + '''
    }

'''
    code += tree[tree.index('    public static void placeTemplate'):tree.index('    /**\n     * @param origin The position below the trunk center')]
    code += tree[tree.index('    public static StructurePlaceSettings getPlacementSettings'):]
    code = code.replace('transformedBlockInfos, template)', 'transformedBlockInfos)')
    code = code.replace('EnvironmentHelpers.isWorldgenReplaceable(stateAt) || Helpers.isBlock(stateAt.getBlock(), BlockTags.LEAVES)',
                        'stateAt.isAir() || stateAt.canBeReplaced() || stateAt.is(BlockTags.LEAVES)')
    code = code.replace('TFCBlockStateProperties.BRANCH_DIRECTION', 'Wood.BRANCH')
    code = code.replace('level.getMinBuildHeight()', 'level.getMinY()').replace('level.getMaxBuildHeight()', 'level.getMaxY()')
    (out / 'TreeHelpers.java').write_text(code)

    source_crop = text('common/blocks/crop/WildCropBlock')
    config = text('config/ServerConfig')
    maturity = method(source_crop, 'public static boolean isMature')
    maturity = maturity.replace('isMature(Level level', 'isMature(CalendarDate date')
    maturity = maturity.replace('Calendars.get(level).getHemispheralCalendarMonthOfYear(SolarCalculator.getInNorthernHemisphere(pos, level))',
                                'date.localMonth(pos.getZ())')
    for key in ('wildCropMaturityStartMonth', 'wildCropMaturityEndMonth'):
        month = re.search(r'"' + key + r'", (Month\.\w+)\)', config)[1]
        maturity = maturity.replace('TFCConfig.SERVER.' + key + '.get()', month)
    part = text('common/blocks/crop/DoubleCropBlock')
    part = part[part.index('    public enum Part implements StringRepresentable'):]
    (out / 'WildCropSeason.java').write_text(tree[:tree.index('package ')] + '''package net.dries007.tfc.fabric;

import java.time.Month;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;

final class WildCropSeason
{
''' + maturity + '\n\n' + part)

    forest = text('world/feature/tree/ForestFeature')
    entry = text('world/feature/tree/ForestConfig')
    body = forest[forest.index('        if (entries.isEmpty()) return null;', forest.index('    private ForestConfig.Entry getTree(')):]
    body = body[:body.index('        return entries.get(index);') + len('        return entries.get(index);')]
    clay = text('world/feature/SoilDiscFeature')
    disc = clay[clay.index('        boolean placed = false;'):clay.index('        return placed;')]
    disc = disc.replace('Helpers.fork(random)', 'random.fork()')
    header = tree[:tree.index('package ')]
    code = header + '''package net.dries007.tfc.fabric;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.dries007.tfc.fabric.world.chunkdata.ForestType;
import net.dries007.tfc.fabric.world.placement.ClimatePlacement;
import net.dries007.tfc.fabric.world.noise.Metaballs2D;
import static net.dries007.tfc.fabric.world.biome.BiomeNoise.SEA_LEVEL_Y;

final class ForestPlacement
{
    record Entry(ClimatePlacement climate, String normal, String dead, String old, int oldGrowthChance,
                 int spoilerOldGrowthChance, int deadChance, int fallenChance)
    {
''' + entry[entry.index('        public boolean isValid'):entry.index('        public ConfiguredFeature<?, ?> getFeature')] + '''    }

    static Entry choose(List<Entry> entries, ForestType type, RandomSource random)
    {
''' + body + '''
    }

    static boolean placeDisc(WorldGenLevel level, BlockPos pos, RandomSource random, Vegetation.Disc config)
    {
''' + disc + '''        return placed;
    }

''' + method(text('world/chunkdata/ChunkData'), 'public float modifyBaseGroundwaterPoint').replace('public float', 'static float') + '\n\n'
    code += method(text('client/overworld/SolarCalculator'), 'public static boolean getInNorthernHemisphere(int z') + '\n}\n'
    (out / 'ForestPlacement.java').write_text(code)


if __name__ == '__main__':
    port_sources(*sys.argv[1:])
