"""Glassworking items and recipes, using the original TFC data."""
import json
from pathlib import Path
import shutil
from stone import loot_node

FABRIC = Path(__file__).resolve().parents[1]
SRC = FABRIC.parent / 'src'
DATA = SRC / 'generated/resources/data'
ASSETS = SRC / 'main/resources/assets/tfc'
ITEMS = {'blowpipe', 'blowpipe_with_glass', 'ceramic_blowpipe_with_glass',
         'silica_glass_batch', 'hematitic_glass_batch', 'olivine_glass_batch',
         'volcanic_glass_batch', 'lens', 'jacks', 'paddle', 'gem_saw', 'wool_cloth'}


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + '\n', encoding='utf-8')


def ingredient(obj):
    return '#' + obj['tag'] if 'tag' in obj else obj['item']


def generate(output):
    output = Path(output)
    for source in (DATA / 'tfc/recipe/glassworking').glob('*.json'):
        target = output / 'data' / source.relative_to(DATA)
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, target)
    for name in ('silica_glass_batch', 'hematitic_glass_batch', 'olivine_glass_batch', 'volcanic_glass_batch',
                 'blowpipe', 'ceramic_blowpipe', 'gem_saw', 'paddle'):
        path = Path('tfc/recipe/crafting') / (name + '.json')
        recipe = read(DATA / path)
        if 'key' in recipe:
            recipe['key'] = {key: ingredient(value) for key, value in recipe['key'].items()}
        if 'ingredients' in recipe:
            recipe['ingredients'] = [ingredient(value) for value in recipe['ingredients']]
        write(output / 'data' / path, recipe)
    # This one special crafting recipe handles either pipe and copies its exact batch.
    write(output / 'data/tfc/recipe/crafting/blowpipe_with_glass.json', {'type': 'tfc:glass_batch_attach'})
    for name in ('glass_batches', 'glass_batches_tier_2', 'glass_batches_tier_3', 'glass_potash', 'gem_powders', 'all_blowpipes', 'glass_blowpipes'):
        path = Path('tfc/tags/item') / (name + '.json')
        tag = read(DATA / path)
        # Saltpeter and some gem powders may be absent from a partial port.
        if name in ('glass_potash', 'gem_powders'):
            tag['values'] = [{'id': v, 'required': False} for v in tag['values']]
        write(output / 'data' / path, tag)
    path = Path('c/tags/item/tools/blowpipe.json')
    write(output / 'data' / path, read(DATA / path))
    for name in ('glass_basin_blocks', 'glass_pouring_table', 'solid_top_face'):
        path = Path('tfc/tags/block') / (name + '.json')
        tag = read(DATA / path)
        tag['values'] = [{'id': v, 'required': False} for v in tag['values']]
        write(output / 'data' / path, tag)
    path = Path('tfc/tags/item/foods/can_be_salted.json')
    tag = read(DATA / path)
    tag['values'] = [{'id': v, 'required': False} for v in tag['values']]
    write(output / 'data' / path, tag)
    path = Path('tfc/tags/item/bowl_powders.json')
    tag = read(DATA / path)
    tag['values'] = [{'id': v, 'required': False} for v in tag['values']]
    write(output / 'data' / path, tag)
    for name in ('silica', 'hematitic', 'olivine', 'volcanic'):

        path = Path('c/tags/item/sands') / (name + '.json')
        write(output / 'data' / path, read(DATA / path))
    path = Path('tfc/tags/block/mineable/glass_saw.json')
    tag = read(DATA / path)
    tag['values'] = [{'id': v, 'required': False} for v in tag['values']]
    write(output / 'data' / path, tag)
    # Replace NeoForge separate-transforms item models with their upstream vanilla models.
    models = output / 'assets/tfc/models/item'
    for name, parent in {'blowpipe': 'empty_gui', 'blowpipe_with_glass': '0',
                         'ceramic_blowpipe_with_glass': 'ceramic_0'}.items():
        write(models / (name + '.json'), {'parent': 'tfc:item/blowpipe/' + parent})
    colors = ('white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray',
              'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black')
    poured = {'poured_glass'} | {color + '_poured_glass' for color in colors}
    blocks = poured | {'glass_basin', 'hot_poured_glass', 'wooden_bowl', 'ceramic/bowl'}
    for name in poured | {'wooden_bowl', 'ceramic/bowl'}:
        path = Path('data/tfc/loot_table/blocks') / (name + '.json')
        write(output / path, loot_node(read(SRC / 'main/resources' / path)))
    # Upstream uses a block-entity renderer for the hot glow; vanilla models preserve the hot shape.
    write(output / 'assets/tfc/models/block/glass_basin.json', {
        'parent': 'minecraft:block/block', 'textures': {'all': 'tfc:block/glass/1', 'particle': '#all'},
        'elements': [{'from': [0, 0, 0], 'to': [16, 1, 16], 'faces': {
            side: {'texture': '#all'} for side in ('north', 'south', 'east', 'west', 'up', 'down')}}]})
    for flat, lower, upper in (('false', [4, 0, 4], [12, 8, 12]), ('true', [0, 0, 0], [16, 1, 16])):
        write(output / ('assets/tfc/models/block/hot_poured_glass_' + flat + '.json'), {
            'parent': 'minecraft:block/block', 'textures': {'all': 'tfc:block/glass/1', 'particle': '#all'},
            'elements': [{'from': lower, 'to': upper, 'faces': {
                side: {'texture': '#all'} for side in ('north', 'south', 'east', 'west', 'up', 'down')}}]})
    return blocks, ITEMS | poured


def finish(output):
    """Use blockstate variants for the newly flattened hot glass."""
    output = Path(output)
    write(output / 'assets/tfc/blockstates/hot_poured_glass.json', {'variants': {
        'flat=false': {'model': 'tfc:block/hot_poured_glass_false'},
        'flat=true': {'model': 'tfc:block/hot_poured_glass_true'}}})
    powders = ('charcoal', 'coke', 'flux', 'kaolinite', 'lime', 'salt', 'soda_ash', 'wood_ash',
               'native_copper', 'native_gold', 'hematite', 'native_silver', 'cassiterite', 'bismuthinite', 'garnierite',
               'malachite', 'magnetite', 'limonite', 'sphalerite', 'tetrahedrite', 'graphite', 'saltpeter', 'sulfur', 'sylvite',
               'amethyst', 'diamond', 'emerald', 'lapis_lazuli', 'opal', 'pyrite', 'ruby', 'sapphire', 'topaz',
               'redstone', 'glowstone', 'blaze_powder', 'gunpowder')
    for block in ('wooden_bowl', 'ceramic/bowl'):
        parts = [{'apply': {'model': 'tfc:block/' + block}}]
        for index, name in enumerate(powders, 1):
            for count in range(1, 17):
                parts.append({'when': {'powder': str(index), 'amount': str(count)},
                              'apply': {'model': f'tfc:block/bowl_contents/{name}_{count}'}})
        write(output / 'assets/tfc/blockstates' / (block + '.json'), {'multipart': parts})
    for name in powders:
        texture = Path('textures/block/powder') / (name + '.png')
        destination = output / 'assets/tfc' / texture
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / texture, destination)
        for count in range(1, 17):
            height = 0.5 + 1.5 * count / 16
            write(output / f'assets/tfc/models/block/bowl_contents/{name}_{count}.json', {
                'parent': 'minecraft:block/block', 'textures': {'all': 'tfc:block/powder/' + name, 'particle': '#all'},
                'elements': [{'from': [4, height, 4], 'to': [12, height, 12],
                              'faces': {'up': {'texture': '#all', 'uv': [0, 0, 16, 16]}}}]})
