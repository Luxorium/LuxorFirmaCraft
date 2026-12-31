"""Resources for the legacy river and salt water registry IDs."""
import json
from pathlib import Path


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')), encoding='utf-8')


def add_tag(path, values):
    tag = json.loads(path.read_text(encoding='utf-8')) if path.exists() else {'values': []}
    for value in values:
        if value not in tag['values']:
            tag['values'].append(value)
    write(path, tag)


def generate(output):
    output = Path(output)
    waters = ['tfc:river_water', 'tfc:salt_water', 'tfc:flowing_salt_water']
    for name in ('water', 'swimmable', 'supports_lily_pad', 'supports_frogspawn',
                 'axolotl_tries_to_find', 'dolphin_tries_to_find', 'frog_tries_to_find_land_near'):
        add_tag(output / f'data/minecraft/tags/fluid/{name}.json', waters)
    add_tag(output / 'data/minecraft/tags/fluid/bubble_column_can_occupy.json', ['tfc:river_water'])
    add_tag(output / 'data/tfc/tags/fluid/fresh_water.json', ['minecraft:water', 'tfc:river_water'])
    add_tag(output / 'data/tfc/tags/fluid/salt_water.json', ['tfc:salt_water', 'tfc:flowing_salt_water'])
    return {'fluid/river_water', 'fluid/salt_water'}, {'bucket/salt_water'}


def finish(output):
    # The upstream bucket model uses NeoForge's fluid-container loader.
    assets = Path(output) / 'assets/tfc'
    write(assets / 'items/bucket/salt_water.json', {
        'model': {'type': 'minecraft:model', 'model': 'minecraft:item/water_bucket'}
    })
    write(assets / 'models/item/bucket/salt_water.json', {
        'parent': 'minecraft:item/generated', 'textures': {'layer0': 'minecraft:item/water_bucket'}
    })
