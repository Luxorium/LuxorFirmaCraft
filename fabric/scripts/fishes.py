"""Package original fish and aquatic-critter loot, models, eggs, buckets and sound definitions."""
import json
import shutil
from pathlib import Path
from stone import loot_node

FABRIC = Path(__file__).resolve().parents[1]
SOURCE = FABRIC.parent / 'src'
ASSETS = SOURCE / 'main/resources/assets/tfc'
DATA = SOURCE / 'generated/resources/data/tfc'
NAMES = ('bluegill', 'crappie', 'lake_trout', 'largemouth_bass', 'rainbow_trout', 'salmon',
         'smallmouth_bass', 'northern_pike', 'burbot', 'arctic_char', 'muksun', 'tilapia',
         'spotted_gudgeon', 'peacock_bass', 'pacu', 'red_piranha')
MARINE = ('cod', 'tropical_fish', 'pufferfish', 'jellyfish')
CRITTERS = ('isopod', 'lobster', 'crayfish', 'horseshoe_crab')
LARGE = ('squid', 'octopoteuthis', 'dolphin', 'manatee', 'orca', 'penguin')


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def copy(source, target):
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, target)


def items():
    return ({'bucket/' + name for name in NAMES + MARINE}
            | {'spawn_egg/' + name for name in NAMES + MARINE + CRITTERS + LARGE})


def fix_damage_tags(value):
    if isinstance(value, dict):
        for key, child in value.items():
            if key == 'tags' and isinstance(child, list):
                for entry in child:
                    if isinstance(entry, dict) and entry.get('id', '').startswith('tfc:'):
                        entry['id'] = '#' + entry['id']
            fix_damage_tags(child)
    elif isinstance(value, list):
        for child in value:
            fix_damage_tags(child)


def finish(directory):
    output = Path(directory)
    assets = output / 'assets/tfc'
    sounds_file = assets / 'sounds.json'
    sounds = json.loads(sounds_file.read_text(encoding='utf-8'))
    original_sounds = json.loads((ASSETS / 'sounds.json').read_text(encoding='utf-8'))
    for name in NAMES + MARINE + CRITTERS + LARGE:
        egg = f'spawn_egg/{name}'
        for rel in (f'textures/item/{egg}.png', f'models/item/{egg}.json'):
            copy(ASSETS / rel, assets / rel)
        write(assets / f'items/{egg}.json', {'model': {'type': 'minecraft:model', 'model': f'tfc:item/{egg}'}})
        if name in NAMES + MARINE:
            bucket = f'bucket/{name}'
            for rel in (f'textures/item/{bucket}.png', f'models/item/{bucket}.json'):
                copy(ASSETS / rel, assets / rel)
            write(assets / f'items/{bucket}.json', {'model': {'type': 'minecraft:model', 'model': f'tfc:item/{bucket}'}})
        if name not in ('salmon', 'cod', 'pufferfish', 'tropical_fish', 'jellyfish', 'squid', 'octopoteuthis', 'dolphin'):
            rel=f'textures/entity/animal/{name}.png'
            copy(ASSETS / rel, assets / rel)
        for action in ('ambient', 'death', 'hurt', 'flop'):
            event=f'entity.{name}.{action}'
            if event in original_sounds:
                sounds[event]=original_sounds[event]
        loot=loot_node(json.loads((DATA / f'loot_table/entities/{name}.json').read_text(encoding='utf-8')))
        fix_damage_tags(loot)
        write(output / f'data/tfc/loot_table/entities/{name}.json', loot)
    copy(ASSETS / 'textures/entity/animal/manatee_algae.png', assets / 'textures/entity/animal/manatee_algae.png')
    for color in ('blue', 'red', 'yellow', 'purple', 'orange'):
        rel=f'textures/entity/animal/jellyfish_{color}.png'
        copy(ASSETS / rel, assets / rel)
    write(sounds_file, sounds)
    print(f'{len(NAMES)} freshwater fish, {len(MARINE)} saltwater fish and {len(CRITTERS)} aquatic critters')
