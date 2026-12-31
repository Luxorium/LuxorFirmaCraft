"""Port original wood chest IDs, recipes, loot and chest sprites."""
from pathlib import Path
import shutil
from stone import read, write, loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'
DATA = ROOT / 'generated/resources/data'
TABLES = ROOT / 'main/resources/data/tfc/loot_table/blocks'


def generate(output):
    output = Path(output)
    woods = sorted(p.stem for p in (ASSETS / 'blockstates/wood/chest').glob('*.json'))
    assert len(woods) == 20
    blocks = {f'wood/{kind}/{wood}' for kind in ('chest', 'trapped_chest') for wood in woods}
    for name in sorted(blocks):
        table = loot_node(read(TABLES / (name + '.json')))
        table['random_sequence'] = 'tfc:blocks/' + name
        write(output / 'data/tfc/loot_table/blocks' / (name + '.json'), table)
        source = DATA / 'tfc/recipe/crafting' / (name + '.json')
        recipe = read(source)
        if recipe['type'] == 'minecraft:crafting_shaped':
            recipe['key'] = {k: v['item'] if 'item' in v else '#' + v['tag'] for k, v in recipe['key'].items()}
        else:
            recipe['ingredients'] = [v['item'] if 'item' in v else '#' + v['tag'] for v in recipe['ingredients']]
        write(output / 'data/tfc/recipe/crafting' / (name + '.json'), recipe)
    for namespace, registry, name in [('c', 'block', 'chests/wooden'), ('c', 'item', 'chests/wooden'),
                                      ('c', 'block', 'chests/trapped'), ('c', 'item', 'chests/trapped'),
                                      ('minecraft', 'block', 'mineable/axe')]:
        source = DATA / namespace / 'tags' / registry / (name + '.json')
        matched = [entry for entry in read(source)['values'] if isinstance(entry, str) and entry.removeprefix('tfc:') in blocks]
        target = output / 'data' / namespace / 'tags' / registry / (name + '.json')
        previous = read(target) if target.exists() else {'values': []}
        previous['values'].extend(entry for entry in matched if entry not in previous['values'])
        write(target, previous)
    for folder in ('normal', 'normal_left', 'normal_right', 'trapped', 'trapped_left', 'trapped_right'):
        for wood in woods:
            src = ASSETS / f'textures/entity/chest/{folder}/{wood}.png'
            dest = output / f'assets/tfc/textures/entity/chest/{folder}/{wood}.png'
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(src, dest)
    return blocks, set(blocks)


def finish(output):
    target = Path(output) / 'assets/tfc/items/wood'
    woods = sorted(p.stem for p in (ASSETS / 'blockstates/wood/chest').glob('*.json'))
    for kind in ('chest', 'trapped_chest'):
        folder = 'trapped' if kind == 'trapped_chest' else 'normal'
        for wood in woods:
            write(target / kind / (wood + '.json'), {'model': {
                'type': 'minecraft:special', 'base': f'tfc:item/wood/{kind}/{wood}',
                'model': {'type': 'minecraft:chest', 'texture': f'tfc:{folder}/{wood}'},
            }})
