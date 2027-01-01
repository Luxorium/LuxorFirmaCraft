"""Build Fabric pottery, firing and manual quern data from the 1.21.x recipes."""
import json
from pathlib import Path
import shutil
import sys

FABRIC = Path(__file__).resolve().parents[1]
SRC = FABRIC.parent / 'src'
DATA = SRC / 'generated/resources/data/tfc'
ASSETS = SRC / 'main/resources/assets/tfc'


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')


def generate(output):
    output = Path(output)
    assets = output / 'assets/tfc'
    data = output / 'data/tfc'
    sounds = assets / 'sounds.json'
    events = read(sounds) if sounds.exists() else {}
    events['item.firestarter.use'] = read(ASSETS / 'sounds.json')['item.firestarter.use']
    write(sounds, events)
    for source in (ASSETS / 'sounds/item/firestarter').glob('*.ogg'):
        target = assets / 'sounds/item/firestarter' / source.name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, target)
    write(assets / 'items/placed_item.json', {'model': {'type': 'minecraft:model', 'model': 'minecraft:item/paper'}})
    write(assets / 'items/pit_kiln.json', {'model': {'type': 'minecraft:model', 'model': 'minecraft:item/paper'}})
    gui = assets / 'textures/gui/large_vessel.png'
    gui.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ASSETS / 'textures/gui/large_vessel.png', gui)
    shutil.copyfile(ASSETS / 'textures/gui/device_image_tooltip.png', assets / 'textures/gui/device_image_tooltip.png')
    write(data / 'tags/item/pit_kiln_logs.json', read(DATA / 'tags/item/pit_kiln_logs.json'))
    write(data / 'tags/item/quern_handstones.json', read(DATA / 'tags/item/quern_handstones.json'))

    def copy(path):
        out = assets / path
        out.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / path, out)

    def model(name):
        path = 'models/block/' + name + '.json'
        copy(path)
        for texture in set(read(ASSETS / path)['textures'].values()):
            if texture.startswith('tfc:'):
                copy('textures/' + texture[4:] + '.png')

    blocks = ['thatch', 'quern', 'white_kaolin_clay', 'pink_kaolin_clay', 'red_kaolin_clay']
    for name in blocks:
        model(name)
        copy(f'blockstates/{name}.json')
        drop = {'type': 'minecraft:item', 'name': 'tfc:' + name}
        if name.endswith('_kaolin_clay'):
            original = read(SRC / f"main/resources/data/tfc/loot_table/blocks/{name}.json")['pools'][0]['entries'][0]
            drop.update(name=original['name'], modifier=[{
                'type': 'minecraft:set_count', 'count': original['functions'][0]['count']
            }])
        write(data / f'loot_table/blocks/{name}.json', {
            'type': 'minecraft:block', 'random_sequence': 'tfc:blocks/' + name,
            'pools': [{'rolls': 1, 'entries': [drop], 'condition': {'type': 'minecraft:survives_explosion'}}]
        })

    stone = read(ASSETS / 'models/item/handstone_healthy.json')
    for element in stone['elements']:
        for face in element['faces'].values():
            face.pop('cullface', None)
        points = [element['from'], element['to']]
        if 'rotation' in element:
            points.append(element['rotation']['origin'])
        for point in points:
            point[:] = [coord * 0.625 + offset for coord, offset in zip(point, (3, 10, 3))]
    write(assets / 'models/block/quern_handstone.json', {'textures': stone['textures'], 'elements': stone['elements']})
    for texture in set(stone['textures'].values()):
        copy('textures/' + texture[4:] + '.png')
    # The handstone is drawn by the block entity renderer so it can rotate.
    write(assets / 'blockstates/quern.json', {'variants': {'': {'model': 'tfc:block/quern'}}})

    states = read(ASSETS / 'blockstates/pit_kiln.json')
    for stage in range(17):
        model(f'pitkiln/pitkiln_{stage}')
    # Item placement and retrieval use the block entity renderer, including after firing.
    write(assets / 'models/block/pitkiln/placed.json', {'textures': {'particle': 'minecraft:block/terracotta'}, 'elements': []})
    for i in range(4):
        states['variants'][f'stage={17+i}'] = {'model': 'tfc:block/pitkiln/placed'}
    placed = {
        'pot': 'firepit_pot_placed', 'unfired_pot': 'firepit_pot_placed_unfired',
        'jug': 'ceramic/jug', 'unfired_jug': 'ceramic/unfired_jug',
        'vessel': 'ceramic/small_vessel', 'unfired_vessel': 'ceramic/small_vessel_unfired'
    }
    for path in sorted((ASSETS / 'models/block/ceramic/small_vessel').glob('*/small_vessel.json')):
        color = path.parent.name
        placed[color + '_glazed_vessel'] = f'ceramic/small_vessel/{color}/small_vessel'
        placed[color + '_unfired_vessel'] = f'ceramic/small_vessel/{color}/small_vessel_unfired'
    for name, path in placed.items():
        model(path)
        dest = assets / f'models/block/{path}.json'
        block_model = read(dest)
        if 'particle' not in block_model['textures']:
            block_model['textures']['particle'] = block_model['textures']['vessel']
            write(dest, block_model)
        write(assets / f'items/placed/ceramic/{name}.json', {
            'model': {'type': 'minecraft:model', 'model': 'tfc:block/' + path}
        })
    model('firepit_grill')
    write(assets / 'items/placed/wrought_iron_grill.json', {
        'model': {'type': 'minecraft:model', 'model': 'tfc:block/firepit_grill'}
    })
    write(assets / 'blockstates/pit_kiln.json', states)

    items = set()
    firing = {}
    for path in sorted((DATA / 'recipe/heating').rglob('*.json')):
        recipe = read(path)
        ingredient = recipe.get('ingredient')
        if not isinstance(ingredient, dict):
            continue
        source = ingredient.get('item', '')
        if not (source.startswith('tfc:ceramic/') and 'unfired_' in source or source == 'tfc:kaolin_clay'):
            continue
        result = recipe['result_item']
        chance = 1
        if 'modifiers' in result:
            chance = result['modifiers'][0]['chance']
            result = result['stack']
        target = result['id']
        assert result['count'] == 1 and source not in firing
        firing[source] = dict(output=target, temperature=recipe['temperature'], chance=chance)
        if target.startswith('tfc:') and target != 'tfc:pan/empty':
            items.add(target[4:])
    assert len(firing) == 63

    grinding = {}
    for path in sorted((DATA / 'recipe/quern/powder').glob('*.json')):
        recipe = read(path)
        result = recipe['result']
        if result['id'] != 'tfc:powder/salt':
            items.add(result['id'][4:])
        ingredient = recipe['ingredient']
        if ingredient == {'tag': 'tfc:fluxstone'}:
            inputs = read(DATA / 'tags/item/fluxstone.json')['values']
        else:
            inputs = [x['item'] for x in (ingredient if isinstance(ingredient, list) else [ingredient])]
        for source in inputs:
            grinding[source] = result

    for path in sorted((DATA / 'recipe/quern/food').glob('*.json')):
        recipe = read(path)
        source, condition = recipe['ingredient']['children']
        assert condition['type'] == 'tfc:not_rotten'
        grinding[source['item']] = recipe['result']['stack']

    # Preserve upstream ingredient and output forms for datapack overrides.
    for path in sorted((DATA / 'recipe/quern').rglob('*.json')):
        write(data / path.relative_to(DATA), read(path))

    items.update(('canola_paste', 'olive_paste'))
    # Some source entries do not yet have Fabric items; optional entries retain
    # the tag's available members without breaking a datapack reload.
    flux = read(DATA / 'tags/item/fluxstone.json')
    flux['values'] = [{'id': value, 'required': False} if isinstance(value, str) else value
                      for value in flux['values']]
    write(data / 'tags/item/fluxstone.json', flux)

    crafting = DATA / 'recipe/crafting'
    recipes = [crafting / (name + '.json') for name in ('firestarter', 'straw', 'straw_from_hay', 'thatch', 'fire_clay', 'quern', 'handstone', 'pink_kaolin_clay', 'red_kaolin_clay')]
    glazes = sorted((crafting / 'ceramic').glob('*_unfired_vessel.json')) + sorted((crafting / 'ceramic/unfired_large_vessel').glob('*.json'))
    assert len(glazes) == 32
    for path in recipes + glazes:
        recipe = read(path)
        if path in glazes:
            items.add(recipe['result']['id'][4:])
        if 'key' in recipe:
            recipe['key'] = {k: v['item'] if 'item' in v else '#' + v['tag'] for k, v in recipe['key'].items()}
            if path.stem == 'handstone':
                recipe['key']['B'] = '#tfc:handstone_materials'
                write(data / 'tags/item/handstone_materials.json', read(DATA.parent / 'c/tags/item/stones.json'))
        else:
            recipe['ingredients'] = [x['item'] for x in recipe['ingredients']]
        write(data / path.relative_to(DATA), recipe)

    write(output / 'tfc/pottery.json', {'items': sorted(items), 'firing': firing, 'grinding': grinding})
    items.update(blocks + ['handstone', 'straw', 'firestarter', 'kaolin_clay'])
    for name in sorted(items):
        assert (ASSETS / f'models/item/{name}.json').is_file(), name
    (FABRIC / 'build').mkdir(exist_ok=True)
    (FABRIC / 'build/pottery-ids.txt').write_text(''.join(name + '\n' for name in sorted(items)), encoding='utf-8')


if __name__ == '__main__':
    generate(sys.argv[1])
