"""Package upstream poultry models, sounds, diet tags and compatible loot."""
import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/tfc'
DATA = ROOT / 'src/generated/resources/data/tfc'
NAMES = ('chicken', 'duck', 'quail')
TEXTURES = ('chick', 'chicken_old', 'chicken_young', 'rooster_old', 'rooster_young',
            'duckling', 'duck_old', 'duck_young', 'drake_old', 'drake_young',
            'quail_chick', 'quail_old', 'quail_young', 'quail_male_old', 'quail_male_young')


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + '\n', encoding='utf8')


def copy(source, target):
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, target)


def generate(output):
    output = Path(output)
    for name in TEXTURES:
        copy(ASSETS / f'textures/entity/animal/{name}.png', output / f'assets/tfc/textures/entity/animal/{name}.png')
    for name in NAMES:
        copy(DATA / f'tags/item/{name}_food.json', output / f'data/tfc/tags/item/{name}_food.json')
    copy(DATA / 'damage_type/pluck.json', output / 'data/tfc/damage_type/pluck.json')
    return set(), {f'spawn_egg/{name}' for name in NAMES}


def finish(output):
    import recipes
    output = Path(output)
    target = output / 'assets/tfc'
    existing = json.loads((target / 'sounds.json').read_text(encoding='utf8'))
    original = json.loads((ASSETS / 'sounds.json').read_text(encoding='utf8'))
    for event in ['entity.rooster.cry'] + [f'entity.{name}.{action}' for name in ('duck', 'quail') for action in ('ambient', 'death', 'hurt', 'step')]:
        existing[event] = original[event]
        for entry in original[event]['sounds']:
            if isinstance(entry, dict) and entry.get('type') == 'event': continue
            resource = entry if isinstance(entry, str) else entry['name']
            if resource.startswith('tfc:'):
                relative = 'sounds/' + resource[4:] + '.ogg'
                copy(ASSETS / relative, target / relative)
    write(target / 'sounds.json', existing)
    for name in NAMES:
        original_loot = json.loads((DATA / f'loot_table/entities/{name}.json').read_text(encoding='utf8'))
        pools = []
        for pool in original_loot['pools']:
            entry = pool['entries'][0]
            old = entry['functions'][0]['count']
            count = {'type': 'tfc:animal_yield', 'min': old['min'], 'max': old['max']} if old['type'] == 'tfc:animal_yield' else old
            converted = {'rolls': pool.get('rolls', 1), 'entries': [{'type': 'minecraft:item', 'name': entry['name'],
                'modifier': {'type': 'minecraft:set_count', 'count': count}}]}
            if pool.get('conditions'):
                converted['condition'] = recipes.loot_conditions(pool['conditions'], set())
            pools.append(converted)
        write(output / f'data/tfc/loot_table/entities/{name}.json', {'type': 'minecraft:entity', 'random_sequence': f'tfc:entities/{name}', 'pools': pools})
