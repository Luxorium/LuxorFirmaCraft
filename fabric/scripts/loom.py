"""Generate original textile recipes and assets for the Fabric hand loom."""
import json
from pathlib import Path
import shutil
from stone import loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'
DATA = ROOT / 'generated/resources/data/tfc'
ITEMS = {'wool', 'wool_yarn', 'spindle', 'jute_fiber', 'burlap_cloth', 'silk_cloth',
         'papyrus_strip', 'soaked_papyrus_strip', 'unrefined_paper'}


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')))


def ingredient(value):
    return '#' + value['tag'] if 'tag' in value else value['item']


def generate(output):
    output = Path(output)
    woods = sorted(p.stem for p in (ASSETS / 'blockstates/wood/loom').glob('*.json'))
    blocks = {'wood/loom/' + wood for wood in woods}
    for wood in woods:
        source = DATA / 'recipe/crafting/wood/loom' / (wood + '.json')
        recipe = json.loads(source.read_text())
        recipe['key'] = {key: ingredient(value) for key, value in recipe['key'].items()}
        write(output / 'data/tfc/recipe/crafting/wood/loom' / source.name, recipe)
        loot = ROOT / 'main/resources/data/tfc/loot_table/blocks/wood/loom' / source.name
        write(output / 'data/tfc/loot_table/blocks/wood/loom' / source.name, loot_node(json.loads(loot.read_text())))
    for name in ('spindle', 'wool_yarn', 'papyrus_strip'):
        recipe = json.loads((DATA / 'recipe/crafting' / (name + '.json')).read_text())
        if 'key' in recipe:
            recipe['key'] = {key: ingredient(value) for key, value in recipe['key'].items()}
        if 'ingredients' in recipe:
            recipe['ingredients'] = [ingredient(value) for value in recipe['ingredients']]
        if 'primary_ingredient' in recipe:
            recipe['primary_ingredient'] = ingredient(recipe['primary_ingredient'])
        write(output / 'data/tfc/recipe/crafting' / (name + '.json'), recipe)
    shutil.copytree(DATA / 'recipe/loom', output / 'data/tfc/tfc/loom_recipe', dirs_exist_ok=True)
    return blocks, blocks | ITEMS
