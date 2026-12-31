"""Compile the upstream mold recipes and two vessel menu backgrounds."""
import json
from pathlib import Path
import shutil
import sys

FABRIC = Path(__file__).resolve().parents[1]
SRC = FABRIC.parent / 'src'


def generate(output):
    output = Path(output)
    recipes = {}
    bells = set()
    for path in sorted((SRC / 'generated/resources/data/tfc/recipe/casting').glob('*.json')):
        raw = json.loads(path.read_text(encoding='utf-8'))
        live = output / 'data/tfc/recipe/casting' / path.name
        live.parent.mkdir(parents=True, exist_ok=True)
        live.write_text(json.dumps(raw, indent=2) + '\n', encoding='utf-8')
        mold = raw['mold']['item']
        fluid = raw['fluid']['fluid']
        result = raw['result']['id']
        assert raw['type'] == 'tfc:casting' and fluid.startswith('tfc:metal/')
        assert mold.startswith('tfc:ceramic/') and raw['result']['count'] == 1
        name = fluid.removeprefix('tfc:metal/')
        choices = recipes.setdefault(mold, {})
        assert name not in choices
        choices[name] = dict(amount=raw['fluid']['amount'], output=result, chance=raw.get('break_chance', 1.0))
        if result.startswith('tfc:') and result.endswith('_bell'):
            bells.add(result[4:])
    assert len(recipes) == 16 and bells == {'brass_bell', 'bronze_bell'}
    (output / 'tfc').mkdir(exist_ok=True, parents=True)
    (output / 'tfc/casting.json').write_text(json.dumps(recipes, indent=2) + '\n', encoding='utf-8')
    for kind in ('single', 'small'):
        path = Path('assets/tfc/textures/gui') / (kind + '_inventory.png')
        (output / path).parent.mkdir(exist_ok=True, parents=True)
        shutil.copyfile(SRC / 'main/resources' / path, output / path)
    (FABRIC / 'build').mkdir(exist_ok=True, parents=True)
    (FABRIC / 'build/casting-ids.txt').write_text(''.join(n + '\n' for n in sorted(bells)), encoding='utf-8')
    print(sum(map(len, recipes.values())), 'metal casting recipes')


if __name__ == '__main__':
    generate(sys.argv[1])
