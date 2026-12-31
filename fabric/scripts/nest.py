"""Import nest-box block assets, loot, and crafting recipe."""
import json
import shutil
from pathlib import Path
from stone import loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
MAIN = ROOT / 'main/resources'
DATA = ROOT / 'generated/resources/data/tfc'


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')))


def generate(output):
    output = Path(output)
    recipe = json.loads((DATA / 'recipe/crafting/nest_box.json').read_text())
    recipe['key'] = {key: value['item'] if 'item' in value else '#' + value['tag'] for key, value in recipe['key'].items()}
    write(output / 'data/tfc/recipe/crafting/nest_box.json', recipe)
    loot = json.loads((MAIN / 'data/tfc/loot_table/blocks/nest_box.json').read_text())
    write(output / 'data/tfc/loot_table/blocks/nest_box.json', loot_node(loot))
    texture = Path('assets/tfc/textures/gui/small_inventory.png')
    (output / texture).parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(MAIN / texture, output / texture)
    return {'nest_box'}, {'nest_box'}
