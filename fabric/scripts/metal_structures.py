"""Import TFC metal bars, grates and trapdoors."""
from pathlib import Path
import shutil
from stone import DATA, UPSTREAM, loot_node, read, write

ASSETS = UPSTREAM / 'main/resources/assets/tfc'
TABLES = UPSTREAM / 'main/resources/data/tfc/loot_table/blocks'
METALS = ('copper', 'bronze', 'bismuth_bronze', 'black_bronze', 'wrought_iron', 'steel', 'black_steel', 'blue_steel', 'red_steel')
WEATHERING = ('copper', 'bronze', 'wrought_iron', 'steel')


def generate(output):
    output = Path(output)
    blocks = {f'metal/{kind}/{metal}' for kind in ('bars','trapdoor','grate','lamp') for metal in METALS}
    blocks.update(f'metal/{kind}/{metal}' for kind in ('exposed_grate','weathered_grate','oxidized_grate') for metal in WEATHERING)
    assert len(blocks) == 48
    for name in sorted(blocks):
        source = read(TABLES / (name + '.json'))
        if '/lamp/' in name:
            for pool in source.get('pools', []):
                for entry in pool.get('entries', []):
                    entry.pop('functions', None)  # MetalLamp copies its tank into the drop.
        table = loot_node(source)
        table['random_sequence'] = 'tfc:blocks/' + name
        write(output / 'data/tfc/loot_table/blocks' / (name + '.json'), table)
    for metal in METALS:
        source = ASSETS / f'textures/block/metal/bars/{metal}.png'
        texture = output / f'assets/tfc/textures/item/metal/bars/{metal}.png'
        texture.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, texture)
        # 26.4's item atlas does not contain block sprites.
        write(output / f'assets/tfc/models/item/metal/bars/{metal}.json', {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': f'tfc:item/metal/bars/{metal}'}
        })
        lamp_recipe = read(DATA / f'tfc/recipe/crafting/metal/lamp/{metal}.json')
        lamp_recipe['ingredients'] = [i['item'] if 'item' in i else '#' + i['tag'] for i in lamp_recipe['ingredients']]
        write(output / f'data/tfc/recipe/crafting/metal/lamp/{metal}.json', lamp_recipe)
        recipe = read(DATA / f'tfc/recipe/crafting/metal/grate/{metal}.json')
        recipe['key'] = {key: value['item'] if 'item' in value else '#' + value['tag'] for key,value in recipe['key'].items()}
        write(output / f'data/tfc/recipe/crafting/metal/grate/{metal}.json', recipe)
    for namespace, group, name in [('minecraft','block','mineable/pickaxe'), ('minecraft','block','trapdoors'),
                                   ('minecraft','item','trapdoors'), ('tfc','block','heat_passable'), ('tfc','item','metal_grates'), ('tfc','block','lamps'), ('tfc','item','lamps')]:
        source = DATA / namespace / 'tags' / group / (name + '.json')
        values = [v for v in read(source)['values'] if isinstance(v,str) and v.startswith('tfc:') and v[4:] in blocks]
        if values:
            target = output / 'data' / namespace / 'tags' / group / (name + '.json')
            old = read(target) if target.exists() else {'values': []}
            old['values'].extend(v for v in values if v not in old['values'])
            write(target, old)
    target = output / 'data/minecraft/tags/block/bars.json'
    old = read(target) if target.exists() else {'values': []}
    old['values'].extend('tfc:metal/bars/' + metal for metal in METALS if 'tfc:metal/bars/' + metal not in old['values'])
    write(target, old)
    items = set(blocks)
    items.add('lamp_glass')
    items.update('metal/unfinished_lamp/' + metal for metal in METALS)
    return blocks, items
