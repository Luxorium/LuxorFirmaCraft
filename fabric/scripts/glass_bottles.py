"""Use upstream glass bottle and jar assets with native filled-item models."""
from pathlib import Path
import json
import shutil

ROOT = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/tfc'
BOTTLES = ('silica_glass_bottle', 'hematitic_glass_bottle', 'olivine_glass_bottle', 'volcanic_glass_bottle')


def generate(output):
    return set(), {*BOTTLES, 'empty_jar'}


def finish(output):
    target = Path(output) / 'assets/tfc'
    overlay = target / 'textures/item/bucket/glass_bottle_overlay.png'
    overlay.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ROOT / 'textures/item/bucket/glass_bottle_overlay.png', overlay)
    for name in BOTTLES:
        model = target / 'models/item' / (name + '_filled.json')
        model.parent.mkdir(parents=True, exist_ok=True)
        model.write_text(json.dumps({'parent': 'minecraft:item/generated', 'textures': {
            'layer0': 'tfc:item/bucket/' + name,
            'layer1': 'tfc:item/bucket/glass_bottle_overlay'}}, separators=(',', ':')))
        item = target / 'items' / (name + '_filled.json')
        item.parent.mkdir(parents=True, exist_ok=True)
        item.write_text(json.dumps({'model': {'type': 'minecraft:model', 'model': 'tfc:item/' + name + '_filled',
            'tints': [{'type': 'minecraft:constant', 'value': -1}, {'type': 'minecraft:constant', 'value': -12615211}]}}, separators=(',', ':')))
