"""Resources needed by TFC's sea ice block."""
import json
from pathlib import Path


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')), encoding='utf-8')


def add_tag(path, values):
    data = json.loads(path.read_text(encoding='utf-8')) if path.exists() else {'values': []}
    for value in values:
        if value not in data['values']:
            data['values'].append(value)
    write(path, data)


def generate(output):
    output = Path(output)
    for namespace, names in {
        'minecraft': ('ice', 'face_occluding_ice_blocks', 'snow_layer_cannot_survive_on', 'mineable/pickaxe'),
        'tfc': ('bear_crawls_on', 'creeping_plant_not_plantable_on', 'cold_ocean_blocks'),
    }.items():
        for name in names:
            add_tag(output / f'data/{namespace}/tags/block/{name}.json', ['tfc:sea_ice'])
    add_tag(output / 'data/tfc/tags/entity_type/spawns_on_cold_blocks.json', [
        {'id': 'tfc:leopard_seal', 'required': False},
        {'id': 'tfc:penguin', 'required': False},
        {'id': 'tfc:polar_bear', 'required': False},
    ])
    write(output / 'data/tfc/loot_table/blocks/sea_ice.json', {
        'type': 'minecraft:block',
        'pools': [{'condition': 'minecraft:tool/can_silk_touch',
                   'entries': [{'type': 'minecraft:item', 'name': 'minecraft:ice'}], 'rolls': 1}],
    })
    return {'sea_ice'}, {'sea_ice'}
