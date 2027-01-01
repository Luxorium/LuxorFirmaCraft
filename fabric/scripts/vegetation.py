"""Adapt TFC's forest, tree template and soil disc logic and package the original data."""
from functools import lru_cache
import json
import re
from pathlib import Path
import shutil
import sys

from stone import loot_node
from surface_features import mapping as surface_features

FABRIC = Path(__file__).resolve().parents[1]
MAIN = FABRIC.parent / 'src/main/resources'
WORLD = MAIN / 'data/tfc/worldgen'
TAGS = MAIN / 'data/tfc/tags/worldgen'
ASSETS = MAIN / 'assets/tfc'
VOLCANIC_GROUNDCOVER = ('cinder_cone_pumice_patch', 'cinder_cone_obsidian_shard_patch',
    'tuya_pumice_patch', 'tuya_obsidian_shard_patch', 'stratovolcano_pumice_patch',
    'stratovolcano_obsidian_shard_patch', 'pumice_shield_volcano_patch', 'obsidian_shard_shield_volcano_patch')


def read(path):
    return json.loads(path.read_text())


def store(path, value):
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_text(json.dumps(value, separators=(',', ':')))


def triangle(spread):
    return {'type': 'minecraft:trapezoid', 'min': -spread, 'max': spread, 'plateau': 0}


@lru_cache(None)
def features(tag):
    if not tag.startswith('#tfc:'):
        return (tag,)
    path = TAGS / 'placed_feature' / (tag[5:] + '.json')
    return tuple(item for entry in read(path)['values'] for item in features(entry)) if path.exists() else ()


@lru_cache(None)
def land_patch_names():
    source = (FABRIC.parent / 'src/main/java/net/dries007/tfc/common/blocks/plant/Plant.java').read_text()
    ordinary = {'STANDARD', 'SHORT_GRASS', 'BEACH_GRASS', 'TALL_GRASS', 'FLOWERBED', 'DRY', 'DEAD_BUSH'}
    extra = {'AZALEA', 'BARREL_CACTUS', 'HIBISCUS', 'KINNIKINNICK', 'MOUNTAIN_HULLWORT', 'PALASH',
             'PENWORTEL', 'PRICKLY_PEAR', 'PRICKLY_PEAR_PURPLE', 'QANTU', 'SHAWIASH', 'SILKEN_PINCUSHION_CACTUS'}
    result = {}
    for name, kind in re.findall(r'^    ([A-Z_]+)\(BlockType\.([A-Z_]+),', source, re.M):
        if kind not in ordinary and name not in extra: continue
        path = 'plant/' + name.lower() + '_patch'
        configured = WORLD / 'configured_feature' / (path + '.json')
        placed = WORLD / 'placed_feature' / (path + '.json')
        if not configured.exists() or not placed.exists(): continue
        data = read(configured)
        if data['type'] not in ('minecraft:random_patch', 'tfc:dynamic_random_patch'): continue
        modifiers = {part['type'].split(':')[-1] for part in read(placed)['placement']}
        if not modifiers <= {'rarity_filter', 'in_square', 'heightmap', 'climate'}: continue
        inner = data['config']['feature']
        if inner != 'tfc:plant/' + name.lower(): continue
        result['tfc:' + path] = 'land_patch/' + name.lower()
    return result


@lru_cache(None)
def crop_patch_names():
    return {ref: 'crop_patch/' + ref.removeprefix('tfc:plant/wild_crop/').removesuffix('_patch')
            for ref in features('#tfc:feature/crops') if ref.startswith('tfc:plant/wild_crop/') and ref.endswith('_patch')}


@lru_cache(None)
def deposit_pass_names():
    return {ref: 'deposit_pass/' + ref.removeprefix('tfc:') for ref in features('#tfc:feature/ore_deposits')}


@lru_cache(None)
def feature_pass_names():
    result = {}
    for name in ('blackberry', 'raspberry', 'blueberry', 'elderberry'):
        result['tfc:plant/' + name + '_bush'] = 'fruit_pass/' + name + '_bush'
    for name in ('strawberry', 'snowberry', 'bunchberry', 'gooseberry', 'cloudberry', 'wintergreen_berry'):
        result['tfc:plant/' + name + '_bush_patch'] = 'fruit_pass/' + name + '_bush_patch'
    result['tfc:plant/banana'] = 'fruit_pass/banana'
    for name in ('cherry', 'green_apple', 'lemon', 'olive', 'orange', 'peach', 'plum', 'red_apple'):
        result['tfc:plant/' + name] = 'fruit_pass/' + name
    for name in ('lotus', 'duckweed', 'green_algae', 'white_water_lily', 'yellow_water_lily', 'purple_water_lily',
                 'sargassum', 'arrowhead', 'bur_reed', 'cattail', 'marigold', 'pickerelweed', 'sago', 'milfoil',
                 'manatee_grass', 'star_grass', 'turtle_grass', 'coontail', 'eel_grass', 'gutweed', 'laminaria',
                 'badderlocks', 'cordgrass', 'sea_lavender', 'phragmite', 'water_taro', 'pistia', 'red_algae'):
        result['tfc:plant/' + name + '_patch'] = 'water_pass/' + name
    for name in ('bird_nest_fern', 'licorice_fern', 'artists_conk', 'ramirezella', 'guzmania', 'vriesea', 'silver_bromeliad', 'tank_bromeliad'):
        result['tfc:plant/' + name + '_patch'] = 'extra_patch/' + name
    for name in ('tree_fern', 'cycad', 'hanging_vines', 'spanish_moss', 'arundo', 'dry_phragmite', 'liana', 'flame_vine', 'jungle_vines'):
        result['tfc:plant/' + name] = 'column_pass/' + name
    result['tfc:plant/saguaro_patch'] = 'extra_patch/saguaro'
    result['tfc:plant/cranberry_bush_patch'] = 'water_pass/cranberry_bush'
    for name in ('anemone_green', 'anemone_purple'):
        result['tfc:plant/' + name + '_patch'] = 'ocean_pass/' + name
    for name in ('anemone_large_orange', 'anemone_large_purple', 'starfish'):
        result['tfc:plant/' + name + '_patch_patch'] = 'water_pass/' + name
    result['tfc:plant/giant_kelp_patch'] = 'water_pass/giant_kelp'
    for name in ('coral_tree', 'coral_mushroom', 'coral_claw', 'atoll_coral_tree', 'atoll_coral_mushroom', 'atoll_coral_claw'):
        result['tfc:' + name] = 'coral_pass/' + name
    for name in ('leafy_kelp', 'winged_kelp'):
        result['tfc:plant/' + name] = 'kelp_pass/' + name
    result['tfc:seaweed_patch'] = 'water_pass/seaweed'
    # Each vein has its own biome selection and decorator random seed.
    vein_types = {'tfc:cluster_vein', 'tfc:disc_vein', 'tfc:pipe_vein', 'tfc:kaolin_disc_vein'}
    for path in sorted((WORLD / 'placed_feature/vein').glob('*.json')):
        configured = WORLD / 'configured_feature/vein' / path.name
        if configured.exists() and read(configured)['type'] in vein_types:
            result['tfc:vein/' + path.stem] = 'vein_pass/' + path.stem
    return result


def feature_mapping():
    base = {name: name for name in ('clay_disc_with_indicator', 'water_clay_disc_with_indicator',
        'forest', 'dead_forest', 'mangrove_forest', 'sticks_forest_patch', 'sticks_shore_patch', 'surface_grasses')}
    mapping = {'tfc:' + name: 'tfc:' + name for name in base}
    mapping['tfc:mollisol_disc'] = 'tfc:mollisol_pass'
    mapping['tfc:erosion'] = 'tfc:erosion_pass'
    mapping['tfc:hydrothermal_vent_patch'] = 'tfc:hydrothermal_pass/vent_patch'
    mapping.update({'tfc:' + name: 'tfc:hydrothermal_pass/' + name for name in
                    ('random_active_hot_spring', 'random_empty_hot_spring', 'lava_hot_spring')})
    mapping.update({'tfc:random_' + name + '_fissure': 'tfc:hydrothermal_pass/random_' + name + '_fissure' for name in
                    ('volcano', 'tuya', 'fuji', 'fuji_spring_water', 'tahoma', 'tahoma_spring_water',
                     'kelimutu', 'kelimutu_spring_water', 'crater_lake', 'crater_lake_spring_water')})
    mapping.update({'tfc:' + name: 'tfc:geology_pass/' + name for name in
                    ('surface_loose_rocks', 'underground_loose_rocks', *VOLCANIC_GROUNDCOVER)})
    mapping.update({'tfc:' + name: 'tfc:hydrology_pass/' + name for name in (
        'flood_fill_lake', 'extra_water_surface_spring', 'glacial_spring', 'ice_sheet_spring',
        'lava_spring', 'lava_surface_spring', 'water_spring', 'water_surface_spring',
        'ocean_ridge_rivulet', 'tuya_rivulet', 'volcano_rivulet', 'tuya_caldera', 'volcano_caldera',
        'fuji_caldera', 'fuji_spring', 'tahoma_caldera', 'tahoma_spring', 'kelimutu_lava',
        'kelimutu_spring_water', 'kelimutu_water', 'wizard_island_lava', 'wizard_island_spring', 'underground_flood_fill_lake', 'glacial_oceanic_spring',
        'fuji_rivulet', 'tahoma_rivulet', 'crater_lake_rivulet', 'crater_lake_sulfur')})
    mapping.update(surface_features())
    mapping.update({'tfc:' + name: 'tfc:cave_pass/' + name for name in
                    ('cave_column', 'cave_spike', 'large_cave_spike', 'calcite', 'mega_calcite', 'icicle')})
    mapping.update({key: 'tfc:' + value for key, value in land_patch_names().items()})
    mapping.update({key: 'tfc:' + value for key, value in crop_patch_names().items()})
    mapping.update({key: 'tfc:' + value for key, value in deposit_pass_names().items()})
    mapping.update({key: 'tfc:' + value for key, value in feature_pass_names().items()})
    return mapping


def biome_features(old):
    groups = [[] for _ in range(max(11, len(old['features'])))]
    mapping = feature_mapping()
    for step, tag in enumerate(old['features']):
        for ref in features(tag):
            target = mapping.get(ref)
            if target is not None and target not in groups[step]: groups[step].append(target)
    return groups


def generate(output):
    data = output / 'data/tfc'
    blocks, no_items, items = set(), {'groundcover/stick'}, set()
    tags = {}
    aliases = {target: source for source, target in feature_mapping().items()}
    if len(aliases) != len(feature_mapping()): raise ValueError('Ambiguous upstream feature aliases')
    biome_order = {'tfc:' + path.stem: [list(dict.fromkeys(features(tag))) for tag in read(path)['features']]
                   for path in sorted((WORLD / 'biome').glob('*.json'))}
    store(output / 'tfc/geology/feature_order.json', {'aliases': aliases, 'biomes': biome_order})

    def tag(path, names):
        tags.setdefault(path, []).extend(names)

    def block(path, loot_source=None):
        blocks.add(path)
        table = Path('loot_table/blocks/' + path + '.json')
        source = Path('loot_table/blocks/' + loot_source + '.json') if loot_source else table
        loot = loot_node(read(MAIN / 'data/tfc' / source))
        loot['random_sequence'] = 'tfc:blocks/' + path
        store(data / table, loot)

    block('plant/giant_kelp_flower')
    for name in ('leafy_kelp', 'winged_kelp'):
        block('plant/' + name)
        block('plant/' + name + '_plant', 'plant/' + name)
        no_items.add('plant/' + name + '_plant')
    block('groundcover/seaweed')
    blocks.add('icicle')
    blocks.add('plant/giant_kelp_plant')
    no_items.add('plant/giant_kelp_plant')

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
    block('tree_roots')
    for name in ('entisol', 'aridisol', 'oxisol', 'fluvisol', 'andisol', 'podzol', 'alfisol', 'mollisol'):
        for kind in ('rooted_dirt', 'muddy_roots'):
            block(kind + '/' + name)
    for name in species:
        for kind in ('log', 'wood', 'stripped_log', 'stripped_wood', 'leaves', 'twig', 'sapling', 'planks'):
            block('wood/' + kind + '/' + name)
        for kind in ('door', 'trapdoor', 'fence', 'log_fence', 'fence_gate', 'button', 'pressure_plate'):
            block('wood/' + kind + '/' + name)
        for suffix in ('_stairs', '_slab'):
            block('wood/planks/' + name + suffix)
        for kind in ('vertical_support', 'horizontal_support'):
            path = 'wood/' + kind + '/' + name
            block(path)
            no_items.add(path)
        items.add('wood/support/' + name)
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
                                 ('wooden_slabs', [key + '_slab' for key in wood('planks')]),
                                 ('wooden_doors', wood('door')), ('wooden_trapdoors', wood('trapdoor')),
                                 ('wooden_fences', wood('fence') + wood('log_fence')),
                                 ('fence_gates', wood('fence_gate')), ('wooden_buttons', wood('button')),
                                 ('wooden_pressure_plates', wood('pressure_plate'))]:
            tag('minecraft/' + registry + '/' + category, values)
    tag('minecraft/block/mineable/axe', logs + sum((wood(kind) for kind in ('planks', 'door', 'trapdoor', 'fence', 'log_fence', 'fence_gate', 'button', 'pressure_plate')), []))
    soils = ('entisol', 'aridisol', 'oxisol', 'fluvisol', 'andisol', 'podzol', 'alfisol', 'mollisol')
    rooted = ['tfc:rooted_dirt/' + name for name in soils]
    muddy = ['tfc:muddy_roots/' + name for name in soils]
    for registry in ('block', 'item'):
        tag('minecraft/' + registry + '/dirt', rooted)
        tag('tfc/' + registry + '/dirt', rooted)
    generated_tags = FABRIC.parent / 'src/generated/resources/data'
    tag('tfc/block/grass', read(generated_tags / 'tfc/tags/block/grass.json')['values'])
    replaceable = read(generated_tags / 'tfc/tags/block/single_block_replaceable.json')['values']
    tag('tfc/block/single_block_replaceable', [{'id': value, 'required': False} for value in replaceable])
    kaolin_hosts = read(generated_tags / 'tfc/tags/block/dirt.json')['values'] + [
        '#tfc:dirt', {'id': '#c:stones', 'required': False}, {'id': '#c:gravels', 'required': False}, 'minecraft:snow_block']
    for path in ('c/tags/block/stones/raw.json', 'c/tags/block/stones/hardened.json', 'c/tags/block/gravels.json'):
        kaolin_hosts.extend(read(generated_tags / path)['values'])
    tag('tfc/block/kaolin_clay_replaceable', kaolin_hosts)
    tag('minecraft/block/mineable/shovel', rooted + muddy)
    tag('c/item/rods/wooden', ['minecraft:stick'] + wood('twig'))
    tag('c/item/tools/shear', ['minecraft:shears'])
    tag('tfc/item/tools/sharp', ['#c:tools/knife', '#minecraft:hoes'])
    tag('tfc/item/twigs', wood('twig'))
    tag('tfc/item/lumber', wood('lumber'))
    tag('tfc/item/support_beams', wood('support'))
    tag('tfc/block/support_beams', wood('horizontal_support') + wood('vertical_support'))
    tag('minecraft/block/mineable/axe', wood('horizontal_support') + wood('vertical_support'))

    generated = FABRIC.parent / 'src/generated/resources/data/tfc'
    tag('tfc/item/inefficient_logging_axes', read(generated / 'tags/item/inefficient_logging_axes.json')['values'])
    for part in ('planks', 'wood', 'door', 'trapdoor', 'fence', 'log_fence', 'fence_gate', 'button', 'pressure_plate'):
        for path in sorted((generated / 'recipe/crafting/wood' / part).glob('*.json')):
            recipe = read(path)
            if recipe['result']['id'][4:] not in blocks:
                continue
            if 'key' in recipe:
                recipe['key'] = {key: value['item'] for key, value in recipe['key'].items()}
            if 'ingredients' in recipe:
                recipe['ingredients'] = [value['item'] for value in recipe['ingredients']]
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
    terrestrial = {}
    plant_source = (FABRIC.parent / 'src/main/java/net/dries007/tfc/common/blocks/plant/Plant.java').read_text()
    types = {'STANDARD', 'SHORT_GRASS', 'BEACH_GRASS', 'TALL_GRASS', 'FLOWERBED', 'CREEPING', 'DRY', 'DEAD_BUSH'}
    extra = {'AZALEA', 'BARREL_CACTUS', 'COBBLESTONE_LICHEN', 'ELEGANT_SUNBURST_LICHEN', 'FLAME_VINE', 'FLAME_VINE_PLANT',
             'GUZMANIA', 'HIBISCUS', 'KINNIKINNICK', 'MOUNTAIN_HULLWORT', 'PALASH', 'PENWORTEL',
             'PRICKLY_PEAR', 'PRICKLY_PEAR_PURPLE', 'QANTU', 'SHAWIASH', 'SILKEN_PINCUSHION_CACTUS',
             'SILVER_BROMELIAD', 'SPANISH_MOSS', 'SPANISH_MOSS_PLANT', 'TANK_BROMELIAD', 'VRIESEA',
             'BIRD_NEST_FERN', 'LICORICE_FERN', 'ARTISTS_CONK', 'RAMIREZELLA', 'HANGING_VINES', 'HANGING_VINES_PLANT',
             'LIANA', 'LIANA_PLANT', 'TREE_FERN', 'TREE_FERN_PLANT', 'CYCAD', 'CYCAD_PLANT',
             'ARUNDO', 'ARUNDO_PLANT', 'DRY_PHRAGMITE', 'DRY_PHRAGMITE_PLANT', 'JUNGLE_VINES', 'GOLDEN_BAMBOO', 'GOLDEN_BAMBOO_SAPLING', 'SAGUARO', 'SAGUARO_PLANT', 'SAGUARO_FRUIT'}
    for name, kind in re.findall(r'^    ([A-Z_]+)\(BlockType\.([A-Z_]+),', plant_source, re.M):
        if kind in types or name in extra:
            path = 'plant/' + name.lower()
            if kind in ('WEEPING', 'TWISTING', 'TWISTING_SOLID', 'BAMBOO_SAPLING', 'BRANCHING_CACTUS'):
                block(path, path.removesuffix('_sapling') if kind == 'BAMBOO_SAPLING' else path.removesuffix('_plant'))
                no_items.add(path)
            else:
                block(path)
            terrestrial[path] = kind
    from plant_pots import generate as generate_pots
    potted = generate_pots(output, terrestrial)
    blocks.update(potted)
    no_items.update(potted)
    def plant_enum_set(name):
        values = re.search(name + r' = EnumSet\.of\((.*?)\);', plant_source, re.S)[1]
        return {'plant/' + value.strip().lower() for value in values.split(',')}
    tinted = plant_enum_set('BLOCK_TINTED_PLANTS') & terrestrial.keys()
    foliage = tinted & plant_enum_set('FOLIAGE_COLOR_PLANTS')
    land_tints = {'grass': sorted(tinted - foliage), 'foliage': sorted(foliage)}
    forest = {}
    for key in ('forest', 'dead_forest', 'mangrove_forest'):
        entries = read(TAGS / 'configured_feature' / (configured(key)['entries'][5:] + '.json'))['values']
        forest[key] = [configured(entry[4:]) for entry in entries]
    soil_names = {entry['soil_disc'] for entries in forest.values() for entry in entries if 'soil_disc' in entry}
    forest_soils = {name: configured(name.removeprefix('tfc:')) for name in sorted(soil_names)}
    trees = {'tfc:tree/' + p.stem: read(p)['config'] for p in sorted((WORLD / 'configured_feature/tree').glob('*.json'))
             if read(p)['type'] in ('tfc:random_tree', 'tfc:overlay_tree', 'tfc:stacked_tree')}
    krummholz = {'tfc:tree/' + p.stem: read(p)['config'] for p in sorted((WORLD / 'configured_feature/tree').glob('*_krummholz.json'))}
    for config in krummholz.values():
        block(config['block'].removeprefix('tfc:'))
    for path in (ASSETS / 'models/block/plant/krummholz_dynamic').glob('*.json'):
        model = read(path)
        if model.get('loader') == 'tfc:krummholz':
            store(output / 'assets/tfc/models/block/plant/krummholz_dynamic' / path.name, model['krummholz'])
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
            feature_type = read(WORLD / 'configured_feature' / (key + '.json'))['type']
            path = key.removesuffix('_patch')
            tall = False
            spreading = False
            if group == 'wild_crops':
                path = path.removeprefix('plant/')
                variants = read(ASSETS / 'blockstates' / (path + '.json')).get('variants', {})
                tall = 'part=top,mature=true' in variants
                spreading = path in ('wild_crop/pumpkin', 'wild_crop/melon')
                if not spreading and not tall and 'mature=true' not in variants:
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
            patches[group].append(dict(block=path, tall=tall, spreading=spreading, tries=config['tries'], spread=config['xz_spread'],
                                       y_spread=config['y_spread'], dynamic=feature_type == 'tfc:dynamic_random_patch',
                                       heightmap='heightmap' in placed, in_square='in_square' in placed,
                                       chance=placed.get('rarity_filter', {}).get('chance', 1), climate=placed.get('climate', {})))
    # Emit each crop as its own placed feature so it receives a separate feature seed.
    for ref, group in crop_patch_names().items():
        crop = ref.removeprefix('tfc:plant/').removesuffix('_patch')
        patch = next((item for item in patches['wild_crops'] if item['block'] == crop), None)
        if patch is not None:
            patches[group] = [patch]
    for ref, group in land_patch_names().items():
        key = ref.removeprefix('tfc:')
        placed = placement(key)
        feature = read(WORLD / 'configured_feature' / (key + '.json'))
        config = feature['config']
        path = config['feature'].removeprefix('tfc:')
        patches[group] = [dict(block=path, tall=False, spreading=False, tries=config.get('tries', 128),
                               spread=config.get('xz_spread', 7), y_spread=config.get('y_spread', 3),
                               dynamic=feature['type'] == 'tfc:dynamic_random_patch', heightmap='heightmap' in placed, in_square='in_square' in placed,
                               chance=placed.get('rarity_filter', {}).get('chance', 1), climate=placed.get('climate', {}))]
    discs = {}
    for key in ('clay_disc', 'water_clay_disc'):
        placed = placement(key + '_with_indicator')
        cfg = configured(key)
        discs[key + '_with_indicator'] = dict(min=cfg['min_radius'], max=cfg['max_radius'], height=cfg['height'],
                                             integrity=cfg.get('integrity', 1), chance=placed['rarity_filter']['chance'],
                                             climate=placed.get('climate', {}), water=placed.get('near_fluid', {}).get('radius', 0))
    feature_passes = {}
    for ref, group in feature_pass_names().items():
        key = ref.removeprefix('tfc:')
        if group.startswith('vein_pass/'):
            continue  # These use the reloadable vein feature codec below.
        feature_passes[group] = {'placement': read(WORLD / 'placed_feature' / (key + '.json'))['placement'],
                                 'feature': read(WORLD / 'configured_feature' / (key + '.json'))}
        if group.startswith(('water_pass/', 'extra_patch/')):
            inner = feature_passes[group]['feature']['config']['feature'].removeprefix('tfc:')
            feature_passes[group]['inner_placement'] = read(WORLD / 'placed_feature' / (inner + '.json'))['placement']
            feature_passes[group]['inner_feature'] = read(WORLD / 'configured_feature' / (inner + '.json'))
    store(output / 'tfc/geology/vegetation.json', dict(wood=species, trees=trees, krummholz=krummholz, terrestrial=terrestrial, land_tints=land_tints, forests=forest, forest_soils=forest_soils, patches=patches, discs=discs, feature_passes=feature_passes))
    for key in [*forest, *patches, *discs, *feature_passes]:
        store(data / 'worldgen/feature' / (key + '.json'), {'type': 'tfc:vegetation', 'group': key})
        store(data / 'worldgen/placed_feature' / (key + '.json'), {'feature': 'tfc:' + key, 'placement': []})
    store(data / 'worldgen/feature/mollisol_pass.json', {'type': 'tfc:mollisol_area'})
    store(data / 'worldgen/placed_feature/mollisol_pass.json', {'feature': 'tfc:mollisol_pass', 'placement': []})
    store(data / 'worldgen/feature/erosion_pass.json', {'type': 'tfc:erosion_pass'})
    store(data / 'worldgen/placed_feature/erosion_pass.json', {'feature': 'tfc:erosion_pass', 'placement': []})
    cave_data = {}
    for name in ('cave_column', 'cave_spike', 'large_cave_spike', 'calcite', 'mega_calcite', 'icicle'):
        configured = read(WORLD / 'configured_feature' / (name + '.json'))
        source_placement = read(WORLD / 'placed_feature' / (name + '.json'))['placement']
        cave_data[name] = {'config': configured['config']}
        for part in source_placement:
            if part['type'] == 'tfc:climate': cave_data[name]['climate'] = part
        placement = [] if name in ('cave_column', 'cave_spike', 'large_cave_spike') else [part for part in source_placement if part['type'] != 'tfc:climate']
        key = 'cave_pass/' + name
        store(data / 'worldgen/feature' / (key + '.json'), {'type': 'tfc:cave_decoration', 'group': name})
        store(data / 'worldgen/placed_feature' / (key + '.json'), {'feature': 'tfc:' + key, 'placement': placement})
    store(output / 'tfc/geology/cave_features.json', cave_data)
    for ref, key in deposit_pass_names().items():
        source = ref.removeprefix('tfc:')
        config = read(WORLD / 'configured_feature' / (source + '.json'))
        placed = read(WORLD / 'placed_feature' / (source + '.json'))
        if config['type'] != 'tfc:soil_disc': raise ValueError('Unsupported deposit feature: ' + ref)
        store(data / 'worldgen/feature' / (key + '.json'), {'type': 'tfc:geology_deposit', 'config': config['config']})
        store(data / 'worldgen/placed_feature' / (key + '.json'), {'feature': 'tfc:' + key, 'placement': placed['placement']})
    for name in ('surface_loose_rocks', 'underground_loose_rocks'):
        placed = read(WORLD / 'placed_feature' / (name + '.json'))
        if name == 'surface_loose_rocks':
            patch = read(WORLD / 'configured_feature' / (name + '.json'))['config']
            placement = placed['placement'] + [
                {'type': 'minecraft:count', 'count': patch['tries']},
                {'type': 'minecraft:offset', 'x': triangle(patch['xz_spread']),
                 'y': triangle(patch['y_spread']), 'z': triangle(patch['xz_spread'])},
                {'type': 'minecraft:heightmap', 'heightmap': 'OCEAN_FLOOR_WG'}]
        else:
            placement = [({'type': 'minecraft:offset', 'x': part['xz_spread'], 'y': part['y_spread'], 'z': part['xz_spread']}
                          if part['type'] == 'minecraft:random_offset' else part) for part in placed['placement']]
        key = 'geology_pass/' + name
        store(data / 'worldgen/feature' / (key + '.json'), {'type': 'tfc:geology_loose_rock'})
        store(data / 'worldgen/placed_feature' / (key + '.json'), {'feature': 'tfc:' + key, 'placement': placement})
    for name in VOLCANIC_GROUNDCOVER:
        patch = read(WORLD / 'configured_feature' / (name + '.json'))['config']
        inner = patch['feature'].removeprefix('tfc:')
        block = read(WORLD / 'configured_feature' / (inner + '.json'))['config']['to_place']['state']['Name']
        source = read(WORLD / 'placed_feature' / (name + '.json'))['placement']
        placement = []
        for part in source:
            if part['type'] in ('tfc:volcano', 'tfc:tuya', 'tfc:stratovolcano'):
                placement.append({'type': 'tfc:volcanic_easing', 'kind': part['type'].removeprefix('tfc:'),
                                  **{k: v for k, v in part.items() if k != 'type'}})
            else:
                placement.append(part)
        placement.extend([{'type': 'minecraft:count', 'count': patch['tries']},
            {'type': 'minecraft:offset', 'x': triangle(patch['xz_spread']), 'y': triangle(patch['y_spread']),
             'z': triangle(patch['xz_spread'])}, {'type': 'minecraft:heightmap', 'heightmap': 'WORLD_SURFACE_WG'}])
        key = 'geology_pass/' + name
        store(data / 'worldgen/feature' / (key + '.json'), {'type': 'tfc:geology_groundcover', 'block': block})
        store(data / 'worldgen/placed_feature' / (key + '.json'), {'feature': 'tfc:' + key, 'placement': placement})
    for ref, key in feature_pass_names().items():
        if not key.startswith('vein_pass/'): continue
        source = ref.removeprefix('tfc:')
        feature = read(WORLD / 'configured_feature' / (source + '.json'))
        placed = read(WORLD / 'placed_feature' / (source + '.json'))
        vein = {'type': feature['type'], 'config': feature['config']}
        if placed['placement']:
            if len(placed['placement']) != 1 or placed['placement'][0]['type'] != 'tfc:climate':
                raise ValueError('Unsupported vein placement: ' + ref)
            vein['climate'] = placed['placement'][0]
        store(data / 'worldgen/feature' / (key + '.json'), {'type': 'tfc:geology_vein', 'vein': vein})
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
                        'ForestTrees.worldgenReplaceable(stateAt) || stateAt.is(BlockTags.LEAVES)')
    code = code.replace('TFCBlockStateProperties.BRANCH_DIRECTION', 'Wood.BRANCH')
    code = code.replace('level.getMinBuildHeight()', 'level.getMinY()').replace('level.getMaxBuildHeight()', 'level.getMaxY()')
    (out / 'TreeHelpers.java').write_text(code)

    source_crop = text('common/blocks/crop/WildCropBlock')
    config = text('config/ServerConfig')
    maturity = method(source_crop, 'public static boolean isMature')
    maturity = maturity.replace('isMature(Level level', 'isMature(CalendarDate date, boolean client')
    maturity = maturity.replace('Calendars.get(level).getHemispheralCalendarMonthOfYear(SolarCalculator.getInNorthernHemisphere(pos, level))',
                                'date.localMonth(pos.getZ())')
    for key in ('wildCropMaturityStartMonth', 'wildCropMaturityEndMonth'):
        value = '(client ? net.dries007.tfc.fabric.config.TFCConfig.CLIENT_SERVER : net.dries007.tfc.fabric.config.TFCConfig.SERVER).'
        maturity = maturity.replace('TFCConfig.SERVER.' + key + '.get()', 'Month.valueOf(' + value + key + '.get().name())')
    part = text('common/blocks/crop/DoubleCropBlock')
    part = part[part.index('    public enum Part implements StringRepresentable'):]
    (out / 'WildCropSeason.java').write_text(tree[:tree.index('package ')] + '''package net.dries007.tfc.fabric;

import java.time.Month;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;

final class WildCropSeason
{
''' + maturity + '''\n\n    static boolean isMature(CalendarDate date, BlockPos pos)\n    {\n        return isMature(date, false, pos);\n    }\n\n''' + part)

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
