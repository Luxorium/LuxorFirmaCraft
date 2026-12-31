"""Adapt static TFC food data and simple heating recipes to Fabric."""
import json
import sys
from pathlib import Path

FABRIC = Path(__file__).resolve().parents[1]
SRC = FABRIC.parent / 'src'
DATA = SRC / 'generated/resources/data/tfc'
ASSETS = SRC / 'main/resources/assets/tfc'

# Vanilla equivalents stay usable before the matching TFC crop or animal is ported.
VANILLA = {name: name for name in (
    'beef', 'chicken', 'mutton', 'rabbit', 'salmon', 'cod', 'tropical_fish',
    'cooked_beef', 'cooked_chicken', 'cooked_mutton', 'cooked_rabbit',
    'cooked_salmon', 'cooked_cod', 'baked_potato', 'carrot', 'potato',
    'dried_kelp', 'melon_slice', 'pumpkin_pie', 'egg'
)}
VANILLA.update(apple='red_apple', bread='wheat_bread', beetroot='beet',
               porkchop='pork', cooked_porkchop='cooked_pork',
               sweet_berries='raspberry', glow_berries='blueberry')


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
        if not item.startswith('tfc:food/') or name.endswith('_sandwich'):
            continue  # Sandwiches need the dynamic meal components.
        assert (ASSETS / 'models/item' / (item[4:] + '.json')).is_file(), item
        foods[item] = food
    ids = sorted(item[4:] for item in foods)
    for item, name in VANILLA.items():
        foods['minecraft:' + item] = definitions[name]
    foods['minecraft:milk_bucket'] = read(DATA / 'tfc/drinkable/milk.json')
    foods['minecraft:potion'] = read(DATA / 'tfc/drinkable/water.json')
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

    # One serializer handles the six whole-grain knife recipes and the 1–8 flour dough batches.
    crafting = {}
    sources = DATA / 'recipe/crafting/food'
    for path in sorted(sources.glob('*_grain.json')):
        recipe = read(path)
        source = recipe['ingredients'][0]['children'][0]['item']
        result = recipe['result']['stack']['id']
        assert source in foods and result in foods
        crafting[source] = dict(result=result, knife=True)
    for path in sorted(sources.glob('*_dough_1.json')):
        recipe = read(path)
        flour = recipe['ingredients'][1]['children'][0]['item']
        dough = recipe['result']['stack']['id']
        assert flour in foods and dough in foods
        crafting[flour] = dict(result=dough, knife=False)
    write(output / 'tfc/survival/grain.json', crafting)
    write(output / 'data/tfc/recipe/food/grain_processing.json', {'type': 'tfc:grain_processing'})
    print(f'{len(ids)} TFC foods, {len(foods)-len(ids)} vanilla mappings, {heating} heating recipes')


if __name__ == '__main__':
    generate(sys.argv[1])
