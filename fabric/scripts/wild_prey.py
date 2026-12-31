"""Package original wild prey textures, spawn eggs and converted loot."""
import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/tfc'
DATA = ROOT / 'src/generated/resources/data/tfc'
NAMES = ('deer', 'caribou', 'bongo', 'gazelle', 'grouse', 'pheasant', 'turkey', 'peafowl', 'boar', 'moose', 'wildebeest')
TEXTURES = ('deer', 'deer_young', 'caribou', 'bongo', 'gazelle', 'boar', 'moose', 'wildebeest') + tuple(
    f'{species}_{sex}' for species in ('grouse', 'pheasant', 'turkey', 'peafowl') for sex in ('male', 'female'))


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + '\n', encoding='utf8')


def generate(output):
    output = Path(output)
    for name in TEXTURES:
        target = output / f'assets/tfc/textures/entity/animal/{name}.png'
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / f'textures/entity/animal/{name}.png', target)
    target = output / 'data/tfc/damage_type/pluck.json'
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(DATA / 'damage_type/pluck.json', target)
    return set(), {f'spawn_egg/{name}' for name in NAMES}


def finish(output):
    import recipes
    output = Path(output)
    for name in NAMES:
        source = DATA / f'loot_table/entities/{name}.json'
        original = json.loads(source.read_text(encoding='utf8'))
        items = {entry['name'] for pool in original['pools'] for entry in pool['entries']}
        result = recipes.convert_loot(original, items, set())
        write(output / f'data/tfc/loot_table/entities/{name}.json', result)
