"""Adapt static TFC food data and simple heating recipes to Fabric."""
import json
import sys
from pathlib import Path

FABRIC = Path(__file__).resolve().parents[1]
SRC = FABRIC.parent / 'src'
DATA = SRC / 'generated/resources/data/tfc'
ASSETS = SRC / 'main/resources/assets/tfc'

def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')


def generate(directory):
    output = Path(directory)
    definitions = {p.stem: read(p) for p in sorted((DATA / 'tfc/food').glob('*.json'))}
    foods = {}
    for name, food in definitions.items():
        item = food['ingredient'].get('item', '')
        if not item.startswith('tfc:food/'):
            continue
        assert (ASSETS / 'models/item' / (item[4:] + '.json')).is_file(), item
        foods[item] = food
    ids = sorted(item[4:] for item in foods)
    foods['minecraft:egg'] = definitions['egg']
    heating = 0
    for path in sorted((DATA / 'recipe/heating/food').glob('*.json')):
        recipe = read(path)
        ingredient = recipe['ingredient']
        children = ingredient.get('children', [ingredient])
        source = children[0].get('item')
        target = recipe.get('result_item', {})
        result = target.get('stack', target)
        if source not in foods or result.get('id') not in foods:
            continue
        foods[source]['cooked'] = result['id']
        foods[source]['temperature'] = recipe['temperature']
        heating += 1

    write(output / 'tfc/survival/food.json', foods)
    (FABRIC / 'build').mkdir(exist_ok=True)
    (FABRIC / 'build/survival-ids.txt').write_text(''.join(item + '\n' for item in ids), encoding='utf-8')

    # Keep the individual recipe keys available for data pack replacements and reload.
    sources = DATA / 'recipe/crafting/food'
    paths = sorted(sources.glob('*_grain.json')) + sorted(sources.glob('*_dough_*.json'))
    for path in paths:
        recipe = read(path)
        knife = path.stem.endswith('_grain')
        source = recipe['ingredients'][0 if knife else 1]['children'][0]['item']
        result = recipe['result']['stack']
        assert source in foods and result['id'] in foods
        assert len(recipe['ingredients']) == result['count'] + 1
        write(output / 'data/tfc/recipe/crafting/food' / path.name, {
            'type': 'tfc:grain_processing', 'input': source, 'result': result['id'],
            'batch': result['count'], 'knife': knife,
        })
    print(f'{len(ids)} TFC foods, {len(foods)-len(ids)} vanilla mappings, {heating} heating recipes')


if __name__ == '__main__':
    generate(sys.argv[1])
