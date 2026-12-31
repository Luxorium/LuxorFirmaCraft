"""Keep the original TFC firepit crafting and model data on Fabric."""
import json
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
    (FABRIC / 'build/firepit-ids.txt').write_text('powder/wood_ash\nstick_bunch\nstick_bundle\n')
    (FABRIC / 'build/firepit-block-ids.txt').write_text('bellows\nfirepit\n')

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

    # The vanilla ingredient codec changed from objects to string ids in 1.21.2.
    for name in ('bellows', 'stick_bundle', 'stick_bunch', 'stick_from_bundle', 'stick_from_bunch', 'stick_from_twigs'):
        path = Path('recipe/crafting') / (name + '.json')
        recipe = read(DATA / path)
        if 'key' in recipe:
            recipe['key'] = {key: ingredient(part) for key, part in recipe['key'].items()}
        else:
            recipe['ingredients'] = [ingredient(part) for part in recipe['ingredients']]
        write(data / path, recipe)
    for name in ('bellows', 'firepit'):
        path = Path('loot_table/blocks') / (name + '.json')
        write(data / path, loot_node(read(MAIN / 'data/tfc' / path)))

    sounds = assets / 'sounds.json'
    events = read(sounds) if sounds.exists() else {}
    events['block.bellows.blow'] = read(ASSETS / 'sounds.json')['block.bellows.blow']
    write(sounds, events)
    for path in ('textures/gui/fire_pit.png', 'sounds/block/bellows/blow1.ogg'):
        (assets / path).parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / path, assets / path)


def finish(output):
    """Use vanilla multipart layers for the original separate TFC log models."""
    assets = Path(output) / 'assets/tfc'
    for path in ASSETS.glob('models/block/firepit_log_*.json'):
        write(assets / path.relative_to(ASSETS), read(path))
    shutil.copytree(ASSETS / 'textures/block/devices/firepit', assets / 'textures/block/devices/firepit', dirs_exist_ok=True)
    parts = []
    for condition, model in read(ASSETS / 'blockstates/firepit.json')['variants'].items():
        when = dict(pair.split('=') for pair in condition.split(','))
        parts.append({'when': when, 'apply': model})
        for log in range(1, 5):
            stage = ('red', 'dried', 'fresh', 'fresh')[log - 1] if when['lit'] == 'true' else ('cold' if log <= 2 else 'fresh')
            count = '|'.join(map(str, range(log, 5)))
            parts.append({'when': {**when, 'logs': count},
                          'apply': {**model, 'model': f'tfc:block/firepit_log_{log}_{stage}'}})
    write(assets / 'blockstates/firepit.json', {'multipart': parts})

    # The original block model consists of a single face. The remaining pieces
    # were supplied by its block entity renderer. Keep the original item mesh.
    model = read(ASSETS / 'models/item/bellows.json')
    write(assets / 'models/block/bellows.json', model)
    for element in model['elements']:
        element['from'][2] = max(0, element['from'][2] - 8)
        element['to'][2] = max(2, element['to'][2] - 8)
    write(assets / 'models/block/bellows_pressed.json', model)
    variants = {}
    for condition, base in read(ASSETS / 'blockstates/bellows.json')['variants'].items():
        variants[condition + ',powered=false'] = base
        variants[condition + ',powered=true'] = {**base, 'model': 'tfc:block/bellows_pressed'}
    write(assets / 'blockstates/bellows.json', {'variants': variants})


if __name__ == '__main__':
    generate(Path(sys.argv[1]))
    finish(Path(sys.argv[1]))
