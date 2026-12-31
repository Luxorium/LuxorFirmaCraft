"""Original bucket assets and fluid whitelists for the Fabric item definitions."""
from pathlib import Path
import json
import shutil

ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'
DATA = ROOT / 'generated/resources/data/tfc'
BUCKETS = ('wooden_bucket', 'metal/bucket/red_steel', 'metal/bucket/blue_steel')


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, separators=(',', ':')), encoding='utf-8')


def generate(output):
    output = Path(output)
    for name in ('wooden', 'red_steel', 'blue_steel'):
        path = output / f'data/tfc/tags/fluid/usable_in_{name}_bucket.json'
        path.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(DATA / f'tags/fluid/usable_in_{name}_bucket.json', path)
    return set(), set(BUCKETS)


def finish(output):
    assets = Path(output) / 'assets/tfc'
    for name in BUCKETS:
        original = json.loads((ASSETS / 'models/item' / (name + '.json')).read_text())['textures']
        overlay = original['fluid'].removeprefix('tfc:')
        target = assets / 'textures' / (overlay + '.png')
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / 'textures' / (overlay + '.png'), target)
        write(assets / 'models/item' / (name + '_filled.json'), {'parent': 'minecraft:item/generated', 'textures': {'layer0': original['base'], 'layer1': original['fluid']}})
        write(assets / 'items' / (name + '_filled.json'), {'model': {'type': 'minecraft:model', 'model': 'tfc:item/' + name + '_filled', 'tints': [{'type': 'minecraft:constant', 'value': -1}, {'type': 'tfc:bucket_fluid'}]}})

        write(assets / 'items' / (name + '.json'), {'model': {'type': 'minecraft:condition', 'property': 'tfc:bucket_filled', 'on_true': {'type': 'minecraft:model', 'model': 'tfc:item/' + name + '_filled', 'tints': [{'type': 'minecraft:constant', 'value': -1}, {'type': 'tfc:bucket_fluid'}]}, 'on_false': {'type': 'minecraft:model', 'model': 'tfc:item/' + name}}})
