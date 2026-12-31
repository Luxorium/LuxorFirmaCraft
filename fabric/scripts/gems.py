"""Package original gems and their polishing, sandpaper and glue recipes."""

import json
import shutil
from pathlib import Path

FABRIC = Path(__file__).resolve().parents[1]
SOURCE = FABRIC.parent / 'src'
ASSETS = SOURCE / 'main/resources/assets/tfc'
DATA = SOURCE / 'generated/resources/data'
NAMES = ('amethyst', 'diamond', 'emerald', 'lapis_lazuli', 'opal', 'pyrite', 'ruby', 'sapphire', 'topaz')


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def finish(directory):
    output = Path(directory)
    assets = output / 'assets/tfc'
    for name in (*('gem/' + gem for gem in NAMES), 'sandpaper', 'glue'):
        for relative in (f'models/item/{name}.json', f'textures/item/{name}.png'):
            target = assets / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ASSETS / relative, target)
        write(assets / f'items/{name}.json', {'model': {'type': 'minecraft:model', 'model': 'tfc:item/' + name}})

    # c:storage_blocks/slime is the upstream common tag. Add the vanilla
    # member where no other common-tag provider supplies it.
    tag = output / 'data/c/tags/item/storage_blocks/slime.json'
    values = read(tag) if tag.exists() else {'values': []}
    if not any((v if isinstance(v, str) else v['id']) == 'minecraft:slime_block' for v in values['values']):
        values['values'].append('minecraft:slime_block')
    write(tag, values)

    for name in ('glue', 'sandpaper'):
        recipe = read(DATA / f'tfc/recipe/crafting/{name}.json')
        assert recipe['type'] == 'minecraft:crafting_shapeless'
        recipe['ingredients'] = ['#' + v['tag'] if 'tag' in v else v['item'] for v in recipe['ingredients']]
        write(output / f'data/tfc/recipe/crafting/{name}.json', recipe)

    for name in NAMES:
        recipe = read(DATA / f'tfc/recipe/crafting/gem/{name}.json')
        assert recipe['type'] == 'tfc:advanced_shapeless_crafting'
        assert recipe.pop('primary_ingredient') == {'item': 'tfc:sandpaper'}
        assert recipe.pop('remainder') == {'modifiers': [{'type': 'tfc:damage_crafting_remainder'}]}
        recipe['type'] = 'tfc:gem_polishing'
        recipe['ingredients'] = [part['item'] for part in recipe['ingredients']]
        write(output / f'data/tfc/recipe/crafting/gem/{name}.json', recipe)
    print('9 gem items and polishing recipes, sandpaper and slime-block glue')
