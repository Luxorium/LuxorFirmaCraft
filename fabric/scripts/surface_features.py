"""Package the original data of surface, shore and cave decorations. SurfaceFeatures.java evaluates it unchanged."""
import json
from pathlib import Path

WORLD = Path(__file__).resolve().parents[2] / 'src/main/resources/data/tfc/worldgen'
CREEPING = ('elegant_sunburst_lichen_patch', 'cobblestone_lichen_patch', 'reindeer_lichen_patch', 'reindeer_lichen_cover',
            'moss_patch', 'moss_cover', 'philodendron_patch', 'philodendron_cover', 'morning_glory_patch',
            'morning_glory_cover', 'ivy_patch')
NAMES = (
    'ice_and_snow', 'cave_guano_patch', 'rotten_flesh_patch', 'humus_patch', 'bone_patch', 'pinecone_patch', 'salt_lick_patch',
    'peat_disc', 'rooted_dirt', 'powder_snow', 'bamboo', 'rare_bamboo', 'bamboo_golden', 'rare_bamboo_golden', 'cave_vegetation',
    'mussel_patch', 'mollusk_patch', 'clam_patch', 'raw_boulder', 'mossy_boulder', 'cobble_boulder', 'raw_boulder_small_patch',
    'mossy_boulder_small_patch', 'cobble_boulder_small_patch', 'guano_patch', 'atoll_guano_patch', 'extra_island_guano_patch',
    'driftwood_patch', 'tide_pool', 'big_tide_pool', 'sea_stacks_patch',
    *('plant/' + name for name in (*CREEPING, 'arundo_forest', 'hanging_vines_cave', 'marsh_jungle_vines', 'mussels_patch',
                                   'barnacles_patch', 'starfish_patch', 'anemone_large_orange_patch', 'anemone_large_purple_patch')))


def read(kind, name):
    return json.loads((WORLD / kind / (name + '.json')).read_text())


def mapping():
    return {'tfc:' + name: 'tfc:surface_pass/' + name for name in (*NAMES, 'geode')}


def store(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')))


def generate(output):
    output = Path(output)
    data = output / 'data/tfc/worldgen'
    placed, configured = {}, {}

    def add(name):
        if name in placed:
            return
        source = read('placed_feature', name)
        target = source['feature'].removeprefix('tfc:')
        placed[name] = {'feature': target, 'placement': source['placement']}
        if target not in configured:
            feature = read('configured_feature', target)
            feature.pop('__comment__', None)
            configured[target] = feature
            if feature['type'] == 'minecraft:random_patch':
                inner = feature['config']['feature'].removeprefix('tfc:')
                feature['config']['feature'] = inner
                add(inner)

    for name in NAMES:
        add(name)
        key = 'surface_pass/' + name
        store(data / 'feature' / (key + '.json'), {'type': 'tfc:surface_decoration', 'group': name})
        store(data / 'placed_feature' / (key + '.json'), {'feature': 'tfc:' + key, 'placement': []})
    store(output / 'tfc/geology/surface_features.json', {'placed': placed, 'configured': configured})

    # Geodes are an engine feature. Only its block state notation changed.
    geode = read('configured_feature', 'geode')
    config = geode['config']
    blocks = config['blocks']
    for key, value in blocks.items():
        if key.endswith('_provider'):
            assert value['type'] == 'minecraft:simple_state_provider'
            blocks[key] = {'id': value['state']['Name']}
    blocks['inner_placements'] = [state['Name'] for state in blocks['inner_placements']]
    store(data / 'feature/surface_pass/geode.json', {'type': 'minecraft:geode', **config})
    store(data / 'placed_feature/surface_pass/geode.json',
          {'feature': 'tfc:surface_pass/geode', 'placement': read('placed_feature', 'geode')['placement']})
