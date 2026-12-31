"""Generate the original firebox resources and crafting recipe."""
import json
from pathlib import Path
import shutil
from stone import loot_node

MAIN = Path(__file__).resolve().parents[2] / 'src/main/resources'
GENERATED = Path(__file__).resolve().parents[2] / 'src/generated/resources'


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')


def generate(output):
    output = Path(output)
    assets = output / 'assets/tfc'
    for rel in ('blockstates/firebox.json', 'models/block/firebox_off.json', 'models/block/firebox_on.json',
                'models/item/firebox.json', 'textures/gui/firebox.png',
                'textures/gui/sprites/container/thermometer.png', 'textures/gui/sprites/container/thermometer_indicator.png'):
        dst = assets / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(MAIN / 'assets/tfc' / rel, dst)
    shutil.copytree(MAIN / 'assets/tfc/textures/block/devices/firebox', assets / 'textures/block/devices/firebox', dirs_exist_ok=True)
    write(assets / 'items/firebox.json', {'model': {'type': 'minecraft:model', 'model': 'tfc:item/firebox'}})
    loot = json.loads((MAIN / 'data/tfc/loot_table/blocks/firebox.json').read_text())
    write(output / 'data/tfc/loot_table/blocks/firebox.json', loot_node(loot))
    recipe = json.loads((GENERATED / 'data/tfc/recipe/crafting/firebox.json').read_text())
    recipe['key'] = {key: ('#' + value['tag'] if 'tag' in value else value['item']) for key, value in recipe['key'].items()}
    write(output / 'data/tfc/recipe/crafting/firebox.json', recipe)
    return set(), set()
