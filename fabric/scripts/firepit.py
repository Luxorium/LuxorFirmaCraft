"""Keep the original TFC firepit crafting and model data on Fabric."""
import json
import re
from pathlib import Path
import shutil
import sys

from stone import loot_node


FABRIC = Path(__file__).resolve().parents[1]
SRC = FABRIC.parent / 'src'
DATA = SRC / 'generated/resources/data/tfc'
MAIN = SRC / 'main/resources'
ASSETS = MAIN / 'assets/tfc'


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, contents):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(contents, indent=2) + '\n', encoding='utf-8')


def ingredient(part):
    return '#' + part['tag'] if 'tag' in part else part['item']


def generate(output):
    output = Path(output)
    data, assets = output / 'data/tfc', output / 'assets/tfc'
    (FABRIC / 'build/firepit-ids.txt').write_text('powder/wood_ash\npowder/lime\npowder/soda_ash\ncactus_wood\ndried_cactus_wood\nstick_bunch\nstick_bundle\nflint_and_pyrite\nwrought_iron_grill\nfood/grain_soup\nfood/fruit_soup\nfood/vegetables_soup\nfood/protein_soup\nfood/dairy_soup\n')
    (FABRIC / 'build/firepit-block-ids.txt').write_text('bellows\nfirepit\ngrill\nstove\npot\nstove_pot\njack_o_lantern\n')

    # The Fabric heating serializer accepts the original TFC recipe format.
    for path in sorted((DATA / 'recipe/heating').rglob('*.json')):
        destination = data / path.relative_to(DATA)
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(path, destination)

    # Keep all original simple, soup, and jam pot recipes for the reload listener.
    source = DATA / 'recipe/pot'
    for path in sorted(source.rglob('*.json')):
        destination = data / 'tfc/pot_recipe' / path.relative_to(source)
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(path, destination)

    # Fuel and heat come from the existing synced TFC data managers.
    for path in sorted(DATA.glob('tags/item/firepit_*.json')):
        tag = read(path)
        tag['values'] = [{'id': value, 'required': False} if isinstance(value, str) and value in
                         ('tfc:peat', 'tfc:peat_grass', 'tfc:groundcover/pinecone', 'tfc:groundcover/driftwood')
                         else value for value in tag['values']]
        write(data / path.relative_to(DATA), tag)

    # Common tags support the vanilla items too, without requiring a separate tag library.
    for tag, items in {'books': ['book', 'writable_book', 'written_book', 'enchanted_book'],
                       'leathers': ['leather']}.items():
        path = output / 'data/c/tags/item' / (tag + '.json')
        values = read(path)['values'] if path.exists() else []
        write(path, {'values': values + ['minecraft:' + key for key in items if 'minecraft:' + key not in values]})

    # Datapacks may add either durable or consumed fire-starting items.
    for name, item in (("starts_fires_with_durability", "minecraft:flint_and_steel"),
                       ("starts_fires_with_items", "minecraft:fire_charge")):
        path = data / 'tags/item' / (name + '.json')
        tag = read(path) if path.exists() else {'values': []}
        if item not in tag['values']: tag['values'].append(item)
        write(path, tag)

    # The vanilla ingredient codec changed from objects to string ids in 1.21.2.
    for name in ('bellows', 'stick_bundle', 'stick_bunch', 'stick_from_bundle', 'stick_from_bunch', 'stick_from_twigs', 'cactus_wood', 'flint_and_pyrite'):
        path = Path('recipe/crafting') / (name + '.json')
        recipe = read(DATA / path)
        if 'key' in recipe:
            recipe['key'] = {key: ingredient(part) for key, part in recipe['key'].items()}
        else:
            recipe['ingredients'] = [ingredient(part) for part in recipe['ingredients']]
        write(data / path, recipe)
    for name in ('bellows', 'firepit', 'grill', 'stove', 'pot', 'stove_pot', 'jack_o_lantern'):
        path = Path('loot_table/blocks') / (name + '.json')
        write(data / path, loot_node(read(MAIN / 'data/tfc' / path)))

    sounds = assets / 'sounds.json'
    events = read(sounds) if sounds.exists() else {}
    events['block.bellows.blow'] = read(ASSETS / 'sounds.json')['block.bellows.blow']
    write(sounds, events)
    for path in ('textures/gui/fire_pit.png', 'textures/gui/fire_pit_grill.png', 'textures/gui/fire_pit_cooking_pot.png', 'sounds/block/bellows/blow1.ogg'):
        (assets / path).parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / path, assets / path)


def finish(output):
    """Use vanilla multipart layers for the original separate TFC log models."""
    assets = Path(output) / 'assets/tfc'
    for path in ASSETS.glob('models/block/firepit_log_*.json'):
        write(assets / path.relative_to(ASSETS), read(path))
    shutil.copytree(ASSETS / 'textures/block/devices/firepit', assets / 'textures/block/devices/firepit', dirs_exist_ok=True)
    # The block entity's discrete state encodes the upstream four-log burn stages.
    source = (FABRIC / 'src/main/java/net/dries007/tfc/fabric/Firepit.java').read_text()
    codes = [int(n) for n in re.search(r'LOG_STAGE_CODES = \{([^}]+)\}', source, re.S)[1].replace('\n', ' ').split(',')]
    assert codes == sorted(set(codes)) and len(codes) == 33 and codes[-1] == 256
    parts = []
    for condition, model in read(ASSETS / 'blockstates/firepit.json')['variants'].items():
        when = dict(pair.split('=') for pair in condition.split(','))
        parts.append({'when': when, 'apply': model})
    names = ('fresh', 'dried', 'red', 'white')
    for axis, y in (('x', 0), ('z', 90)):
        for stage, code in enumerate(codes):
            values = (4, 4, 0, 0) if code == 256 else ((code >> 6) & 3, (code >> 4) & 3, (code >> 2) & 3, code & 3)
            for log, value in enumerate(values, 1):
                name = 'cold' if value == 4 else names[value]
                count = '|'.join(map(str, range(log, 5)))
                model = {'model': f'tfc:block/firepit_log_{log}_{name}'}
                if y: model['y'] = y
                parts.append({'when': {'axis': axis, 'logs': count, 'log_stage': str(stage)}, 'apply': model})
    write(assets / 'blockstates/firepit.json', {'multipart': parts})
    # Grills retain the same changing logs below their raised cooking surface.
    grill_parts = read(ASSETS / 'blockstates/grill.json')['multipart'] + parts[4:]
    write(assets / 'blockstates/grill.json', {'multipart': grill_parts})
    pot_parts = read(ASSETS / 'blockstates/pot.json')['multipart'] + parts[4:]
    write(assets / 'blockstates/pot.json', {'multipart': pot_parts})

    # Stoves hold the same logs, three pixels higher on the brick base.
    raised = []
    for part in parts[4:]:
        name = part['apply']['model'].removeprefix('tfc:block/')
        if not (assets / f'models/block/stove_{name}.json').exists():
            model = read(ASSETS / f'models/block/{name}.json')
            shape = read(ASSETS / f'models/block/{model["parent"].removeprefix("tfc:block/")}.json') if 'parent' in model and model['parent'].startswith('tfc:') else model
            elements = json.loads(json.dumps(shape['elements']))
            for element in elements:
                for corner in ('from', 'to'): element[corner][1] += 3
                if 'rotation' in element: element['rotation']['origin'][1] += 3
            write(assets / f'models/block/stove_{name}.json', {**shape, 'elements': elements, 'textures': {**shape.get('textures', {}), **model.get('textures', {})}})
        raised.append({'when': part['when'], 'apply': {**part['apply'], 'model': f'tfc:block/stove_{name}'}})
    for name in ('stove', 'stove_pot'):
        original = read(ASSETS / f'blockstates/{name}.json')
        base = original.get('multipart') or [{'when': dict(pair.split('=') for pair in condition.split(',')), 'apply': model}
                                             for condition, model in original['variants'].items()]
        write(assets / f'blockstates/{name}.json', {'multipart': base + raised})

    # The animated bellows block entity renders the moving back and folds.
    write(assets / 'models/block/bellows.json', read(ASSETS / 'models/block/bellows.json'))
    write(assets / 'blockstates/bellows.json', read(ASSETS / 'blockstates/bellows.json'))


if __name__ == '__main__':
    generate(Path(sys.argv[1]))
    finish(Path(sys.argv[1]))
