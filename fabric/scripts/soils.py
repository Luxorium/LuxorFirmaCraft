"""Import the original soil, sand and raw sandstone resources."""

import json
from pathlib import Path
from stone import loot_node

FABRIC = Path(__file__).resolve().parents[1]
ROOT = FABRIC.parent / 'src'
MAIN = ROOT / 'main/resources'
GENERATED = ROOT / 'generated/resources/data'
VARIANTS = ('entisol', 'aridisol', 'oxisol', 'fluvisol', 'andisol', 'podzol', 'alfisol', 'mollisol')
COLORS = ('brown', 'white', 'black', 'red', 'yellow', 'green', 'pink')


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')


def generate(output):
    output = Path(output)
    blocks = {f'{kind}/{variant}' for kind in ('dirt', 'grass', 'duff', 'clay', 'clay_grass', 'clay_duff', 'grass_path', 'farmland', 'coarse_dirt', 'mud') for variant in VARIANTS}
    blocks.update({'kaolin_clay_grass', 'hardened_clay'})
    blocks |= {f'sand/{color}' for color in COLORS}
    blocks |= {f'raw_sandstone/{color}{suffix}' for color in COLORS for suffix in ('', '_slab', '_stairs', '_wall')}
    available = {'tfc:' + name for name in blocks} | {'tfc:red_kaolin_clay'}

    for name in sorted(blocks):
        source = MAIN / 'data/tfc/loot_table/blocks' / (name + '.json')
        table = loot_node(read(source))
        table['random_sequence'] = 'tfc:blocks/' + name
        write(output / 'data/tfc/loot_table/blocks' / (name + '.json'), table)

    # Preserve other adapters' tag values and import the upstream memberships
    # for these registered blocks, without retaining unavailable entries.
    for namespace in ('tfc', 'minecraft', 'c'):
        for registry in ('block', 'item'):
            folder = GENERATED / namespace / 'tags' / registry
            if not folder.exists():
                continue
            for source in sorted(folder.rglob('*.json')):
                values = [value for value in read(source)['values'] if isinstance(value, str) and value in available]
                if not values:
                    continue
                target = output / 'data' / source.relative_to(GENERATED)
                if target.name == 'snow_layer_cannot_survive_on.json':
                    target = target.with_name('cannot_support_snow_layer.json')
                existing = read(target) if target.exists() else {'values': []}
                existing['values'].extend(value for value in values if value not in existing['values'])
                write(target, existing)

    # Preserve the full upstream ingredients as optional tag entries. Other
    # soil families can become live later without invalidating these recipes.
    for kind in ('dirt', 'clay'):
        for variant in VARIANTS:
            source = GENERATED / 'tfc/recipe/landslide' / kind / (variant + '.json')
            recipe = read(source)
            tag = f'definitions/landslide/{kind}/{variant}'
            write(output / 'data/tfc/tags/block' / (tag + '.json'), {
                'values': [{'id': name, 'required': False} for name in recipe['ingredient']]})
            recipe['ingredient'] = '#tfc:' + tag
            write(output / 'data/tfc/recipe/landslide' / kind / (variant + '.json'), recipe)

    # Upstream also permits crops on vanilla farmland.
    farmland_tag = output / 'data/tfc/tags/block/farmlands.json'
    farmland = read(farmland_tag) if farmland_tag.exists() else {'values': []}
    if 'minecraft:farmland' not in farmland['values']:
        farmland['values'].append('minecraft:farmland')
    write(farmland_tag, farmland)

    # Pottery registers red kaolin clay and its item before resources are loaded.
    source = GENERATED / 'tfc/recipe/landslide/red_kaolin_clay.json'
    write(output / 'data/tfc/recipe/landslide/red_kaolin_clay.json', read(source))

    # The upstream minecraft:dirt tag names tfc:grass and tfc:dirt indirectly.
    for registry in ('block', 'item'):
        target = output / 'data/minecraft/tags' / registry / 'dirt.json'
        existing = read(target) if target.exists() else {'values': []}
        values = [f'tfc:{kind}/{variant}' for kind in ('dirt', 'grass', 'duff') for variant in VARIANTS]
        existing['values'].extend(value for value in values if value not in existing['values'])
        write(target, existing)

    return blocks, set(blocks)
