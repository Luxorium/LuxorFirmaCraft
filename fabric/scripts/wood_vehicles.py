"""Original species boat and chest-minecart recipes, sprites and entity textures."""
import json
import shutil
from pathlib import Path
from wood_signs import palette_sprite

ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'
DATA = ROOT / 'generated/resources/data/tfc'


def ingredient(value):
    return '#' + value['tag'] if 'tag' in value else value['item']


def generate(output):
    output = Path(output)
    woods = sorted(path.stem for path in (ASSETS / 'models/item/wood/boat').glob('*.json'))
    assert len(woods) == 20
    items = {'wood/' + kind + '/' + wood for kind in ('boat', 'chest_minecart') for wood in woods}
    for wood in woods:
        sprite = output / f'assets/tfc/textures/item/wood/boat_{wood}.png'
        sprite.parent.mkdir(parents=True, exist_ok=True)
        if wood == 'palm':
            shutil.copyfile(ASSETS / 'textures/item/wood/boat_palm.png', sprite)
        else:
            palette_sprite(ASSETS / 'textures/item/wood/boat.png', ASSETS / 'textures/color_palettes/wood/planks/palette.png',
                ASSETS / f'textures/color_palettes/wood/plank_items/{wood}.png', sprite)
        for folder in ('boat', 'chest_boat'):
            target = output / f'assets/tfc/textures/entity/{folder}/{wood}.png'
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ASSETS / f'textures/entity/{folder}/{wood}.png', target)
        for kind in ('boat', 'chest_minecart'):
            path = DATA / 'recipe/crafting/wood' / kind / (wood + '.json')
            recipe = json.loads(path.read_text())
            if 'key' in recipe: recipe['key'] = {key: ingredient(value) for key, value in recipe['key'].items()}
            if 'ingredients' in recipe: recipe['ingredients'] = [ingredient(value) for value in recipe['ingredients']]
            target = output / 'data/tfc/recipe/crafting/wood' / kind / path.name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(json.dumps(recipe, separators=(',', ':')))
    return set(), items
