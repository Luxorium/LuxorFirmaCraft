"""Original sewing-table assets, crafting and sewing patterns."""
import json
from pathlib import Path
import shutil
from stone import loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'
DATA = ROOT / 'generated/resources/data/tfc'


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')))


def ingredient(value):
    return '#' + value['tag'] if 'tag' in value else value['item']


def generate(output):
    output = Path(output)
    blocks = set()
    for family in ('sewing_table', 'scribing_table'):
        woods = sorted(p.stem for p in (ASSETS / 'blockstates/wood' / family).glob('*.json'))
        blocks.update('wood/' + family + '/' + wood for wood in woods)
        for wood in woods:
            source = DATA / 'recipe/crafting/wood' / family / (wood + '.json')
            recipe = json.loads(source.read_text())
            recipe['key'] = {key: ingredient(value) for key, value in recipe['key'].items()}
            write(output / 'data/tfc/recipe/crafting/wood' / family / source.name, recipe)
            loot = ROOT / 'main/resources/data/tfc/loot_table/blocks/wood' / family / source.name
            write(output / 'data/tfc/loot_table/blocks/wood' / family / source.name, loot_node(json.loads(loot.read_text())))
    needle = json.loads((DATA / 'recipe/crafting/bone_needle.json').read_text())
    needle['ingredients'] = [ingredient(value) for value in needle['ingredients']]
    needle['primary_ingredient'] = ingredient(needle['primary_ingredient'])
    write(output / 'data/tfc/recipe/crafting/bone_needle.json', needle)
    shutil.copytree(DATA / 'recipe/sewing', output / 'data/tfc/recipe/sewing', dirs_exist_ok=True)
    for texture in ('sewing.png', 'scribing_table.png'):
        target = output / 'assets/tfc/textures/gui' / texture
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / 'textures/gui' / texture, target)
    return blocks, blocks | {'bone_needle'}
