"""Port upstream anvil blocks, menus and recipes for registered Fabric content."""

import json
import shutil
from pathlib import Path
from recipes import ingredient
from stone import loot_node

FABRIC = Path(__file__).resolve().parents[1]
SOURCE = FABRIC.parent / 'src'
MAIN = SOURCE / 'main/resources'
DATA = SOURCE / 'generated/resources/data'
ROCKS = ('andesite', 'basalt', 'dacite', 'diorite', 'gabbro', 'granite', 'rhyolite')
METALS = ('copper', 'bronze', 'bismuth_bronze', 'black_bronze', 'wrought_iron', 'steel', 'black_steel', 'blue_steel', 'red_steel')


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def generate(directory):
    blocks = {'rock/anvil/' + name for name in ROCKS} | {'metal/anvil/' + name for name in METALS}
    for path in sorted(blocks):
        assert (MAIN / 'assets/tfc/blockstates' / (path + '.json')).is_file(), path
        assert (MAIN / 'assets/tfc/models/item' / (path + '.json')).is_file(), path
    return blocks, set(blocks)


def finish(directory, registered_items):
    output = Path(directory)
    items = {'tfc:' + item for item in registered_items}
    assets = output / 'assets/tfc/textures/gui'
    assets.mkdir(parents=True, exist_ok=True)
    for texture in ('anvil.png', 'anvil_plan.png'):
        shutil.copyfile(MAIN / 'assets/tfc/textures/gui' / texture, assets / texture)
    sound_file = output / 'assets/tfc/sounds.json'
    sounds = read(sound_file)
    original = read(MAIN / 'assets/tfc/sounds.json')
    sounds['block.anvil.hit'] = original['block.anvil.hit']
    write(sound_file, sounds)
    for sound in original['block.anvil.hit']['sounds']:
        relative = Path('sounds', sound.removeprefix('tfc:') + '.ogg')
        destination = output / 'assets/tfc' / relative
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(MAIN / 'assets/tfc' / relative, destination)
    for prefix, names in (('rock', ROCKS), ('metal', METALS)):
        for name in names:
            relative = Path(f'data/tfc/loot_table/blocks/{prefix}/anvil/{name}.json')
            loot = loot_node(read(MAIN / relative))
            loot['random_sequence'] = f'tfc:blocks/{prefix}/anvil/{name}'
            write(output / relative, loot)

    counts = {'anvil': 0, 'welding': 0, 'crafting': 0}
    for family in ('anvil', 'welding'):
        for path in sorted((DATA / 'tfc/recipe' / family).rglob('*.json')):
            data = read(path)
            result = data['result']['id']
            if not result.startswith('minecraft:') and result not in items:
                continue
            fields = ('ingredient',) if family == 'anvil' else ('first_input', 'second_input')
            converted = {field: ingredient(data[field], output, items) for field in fields}
            if any(value is None for value in converted.values()):
                continue
            data.update(converted)
            write(output / 'data' / path.relative_to(DATA), data)
            counts[family] += 1
    for name in METALS:
        path = DATA / f'tfc/recipe/crafting/metal/anvil/{name}.json'
        data = read(path)
        key = {symbol: ingredient(value, output, items) for symbol, value in data['key'].items()}
        if data['result']['id'] not in items or any(value is None for value in key.values()):
            continue
        data['key'] = key
        write(output / 'data' / path.relative_to(DATA), data)
        counts['crafting'] += 1
    print(f"{counts['anvil']} anvil, {counts['welding']} welding and {counts['crafting']} metal anvil crafting recipes")
