"""Glow arrows, the golden bamboo block and pile items, from the original resources."""
import json
import shutil
from pathlib import Path
from stone import loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + '\n', encoding='utf8')


def generate(output):
    output = Path(output)
    for name in ('textures/entity/projectiles/glow_arrow.png',):
        target = output / 'assets/tfc' / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / name, target)
    source = ROOT / 'main/resources/data/tfc/loot_table/blocks/golden_bamboo_block.json'
    write(output / 'data/tfc/loot_table/blocks/golden_bamboo_block.json', loot_node(json.loads(source.read_text(encoding='utf8'))))
    # Deliberate fix: the original craftable arrow is missing from this tag, so no bow could fire it.
    write(output / 'data/minecraft/tags/item/arrows.json', {'values': ['tfc:glow_arrow']})
    return {'golden_bamboo_block'}, {'golden_bamboo_block', 'glow_arrow', 'snow_pile', 'ice_pile'}
