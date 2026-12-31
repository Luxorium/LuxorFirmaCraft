"""Adapt upstream knapping ingredients to the current vanilla ingredient codec."""

import json
from pathlib import Path
import shutil
import sys


SRC = Path(__file__).resolve().parents[2] / 'src'
DATA = SRC / 'generated/resources/data/tfc'
ASSETS = SRC / 'main/resources/assets/tfc'


def generate(output: Path):
    def write(path, contents):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(contents, indent=2) + '\n', encoding='utf-8')

    data = output / 'data/tfc'
    for path in [*DATA.glob('tags/item/*_knapping.json'), *DATA.glob('tags/item/stones/loose/*.json')]:
        write(data / path.relative_to(DATA), json.loads(path.read_text()))

    for path in sorted(DATA.glob('recipe/knapping/**/*.json')):
        recipe = json.loads(path.read_text())
        if 'ingredient' in recipe:
            ingredient = recipe['ingredient']
            recipe['ingredient'] = '#' + ingredient['tag'] if 'tag' in ingredient else ingredient['item']
        write(data / path.relative_to(DATA), recipe)

    for path in DATA.glob('recipe/crafting/ceramic/unfired_*_to_*clay.json'):
        recipe = json.loads(path.read_text())
        recipe['ingredients'] = [ingredient['item'] for ingredient in recipe['ingredients']]
        write(data / path.relative_to(DATA), recipe)

    assets = output / 'assets/tfc'
    sounds = json.loads((ASSETS / 'sounds.json').read_text())
    write(assets / 'sounds.json', {name: value for name, value in sounds.items() if name.startswith('item.knapping.')})
    shutil.copytree(ASSETS / 'sounds/item/knapping', assets / 'sounds/item/knapping', dirs_exist_ok=True)


if __name__ == '__main__':
    generate(Path(sys.argv[1]))
