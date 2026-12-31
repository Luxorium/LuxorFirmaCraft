"""Wood shelf and four-slot tool-rack blocks, recipes, models, and loot."""
from pathlib import Path
from stone import read, write, loot_node
from wood_signs import palette_sprite

ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'
DATA = ROOT / 'generated/resources/data'
TABLES = ROOT / 'main/resources/data/tfc/loot_table/blocks'


def generate(output):
    output = Path(output)
    woods = sorted(path.stem for path in (ASSETS / 'blockstates/wood/shelf').glob('*.json'))
    assert len(woods) == 20
    # Upstream derives the shelf side and top sprites from its planks palette.
    for wood in woods:
        for texture in ('top', 'side'):
            palette_sprite(ASSETS / f'textures/block/wood/bookshelf/{texture}.png',
                ASSETS / 'textures/color_palettes/wood/planks/palette.png',
                ASSETS / f'textures/color_palettes/wood/planks/{wood}.png',
                output / f'assets/tfc/textures/block/wood/bookshelf/{texture}_{wood}.png')
    blocks = {f'wood/{kind}/{wood}' for kind in ('shelf', 'tool_rack', 'workbench', 'bookshelf', 'lectern', 'crate') for wood in woods}
    blocks.update('wood/planks/palm_mosaic' + suffix for suffix in ('', '_stairs', '_slab'))
    blocks.add('fire_brick_shelf')
    potted = {'wood/potted_sapling/' + wood for wood in woods}
    blocks.update(potted)
    for name in sorted(blocks):
        table = loot_node(read(TABLES / (name + '.json')))
        table['random_sequence'] = 'tfc:blocks/' + name
        write(output / 'data/tfc/loot_table/blocks' / (name + '.json'), table)
        if name in potted:
            continue
        recipe = read(DATA / 'tfc/recipe/crafting' / (name + '.json'))
        recipe['key'] = {k: v['item'] if 'item' in v else '#' + v['tag'] for k,v in recipe['key'].items()}
        write(output / 'data/tfc/recipe/crafting' / (name + '.json'), recipe)
    shelves = ['tfc:wood/bookshelf/' + wood for wood in woods]
    for namespace, name in (('tfc', 'wood_bookshelves'), ('minecraft', 'enchantment_power_provider')):
        target = output / 'data' / namespace / 'tags/block' / (name + '.json')
        old = read(target) if target.exists() else {'values': []}
        old['values'].extend(value for value in shelves if value not in old['values'])
        write(target, old)
    return blocks, set(blocks) - potted
