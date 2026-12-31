"""Import original dairy livestock textures, diet tags, sound assets and entity loot."""
import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/tfc'
DATA = ROOT / 'src/generated/resources/data/tfc'
NAMES = ('cow', 'yak', 'sheep', 'alpaca', 'goat', 'pig', 'musk_ox')

def copy(source, target):
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, target)

def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + '\n', encoding='utf8')

def generate(output):
    output = Path(output)
    for name in NAMES:
        for age in ('young', 'old'):
            path = f'textures/entity/animal/{name}_{age}.png'
            copy(ASSETS / path, output / 'assets/tfc' / path)
        copy(DATA / f'tags/item/{name}_food.json', output / f'data/tfc/tags/item/{name}_food.json')
    return set(), {f'spawn_egg/{name}' for name in NAMES}

def finish(output):
    import recipes
    output = Path(output)
    for name in NAMES:
        original = json.loads((DATA / f'loot_table/entities/{name}.json').read_text(encoding='utf8'))
        pools = []
        for pool in original['pools']:
            entry = pool['entries'][0]
            converted_entry = {'type': 'minecraft:item', 'name': entry['name']}
            if entry.get('functions'):
                old = entry['functions'][0]['count']
                count = {'type': 'tfc:animal_yield', 'min': old['min'], 'max': old['max']} if old.get('type') == 'tfc:animal_yield' else old
                converted_entry['modifier'] = {'type': 'minecraft:set_count', 'count': count}
            converted = {'rolls': pool.get('rolls', 1), 'entries': [converted_entry]}
            if pool.get('conditions'):
                converted['condition'] = ({'type': 'tfc:is_male'} if pool['conditions'] == [{'condition': 'tfc:is_male'}] else recipes.loot_conditions(pool['conditions'], set()))
            pools.append(converted)
        write(output / f'data/tfc/loot_table/entities/{name}.json', {'type':'minecraft:entity', 'random_sequence':f'tfc:entities/{name}', 'pools':pools})
