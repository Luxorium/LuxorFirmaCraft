"""Import composter and compost resources from the original data."""
import json
from pathlib import Path
from stone import loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
MAIN = ROOT / 'main/resources'
DATA = ROOT / 'generated/resources/data/tfc'


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')))


def ingredient(value):
    return value['item'] if 'item' in value else '#' + value['tag']


def generate(output):
    output = Path(output)
    for name in ('composter', 'rotten_compost'):
        recipe = json.loads((DATA / 'recipe/crafting' / (name + '.json')).read_text())
        if 'key' in recipe:
            recipe['key'] = {key: ingredient(value) for key, value in recipe['key'].items()}
        if 'ingredients' in recipe:
            recipe['ingredients'] = [ingredient(value) for value in recipe['ingredients']]
        write(output / 'data/tfc/recipe/crafting' / (name + '.json'), recipe)
    loot = json.loads((MAIN / 'data/tfc/loot_table/blocks/composter.json').read_text())
    write(output / 'data/tfc/loot_table/blocks/composter.json', loot_node(loot))
    # recipes.finish imports the original tags and marks unavailable item IDs optional.
    return {'composter'}, {'composter', 'compost', 'rotten_compost'}


def finish(output):
    state = json.loads((MAIN / 'assets/tfc/blockstates/composter.json').read_text())
    for part in state['multipart']:
        if 'when' in part and 'stage' in part['when']:
            part['when']['stage'] = str(part['when']['stage'])
    write(Path(output) / 'assets/tfc/blockstates/composter.json', state)
