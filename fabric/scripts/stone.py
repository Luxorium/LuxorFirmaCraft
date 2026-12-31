"""Adapt the TFC rock tables, tags and crafting patterns to Minecraft 26.4.1."""

import json
import sys
from pathlib import Path

FABRIC = Path(__file__).resolve().parents[1]
UPSTREAM = FABRIC.parent / 'src'
DATA = UPSTREAM / 'generated/resources/data'
LOOT = UPSTREAM / 'main/resources/data/tfc/loot_table/blocks/rock'
KINDS = ('raw', 'hardened', 'smooth', 'cobble', 'bricks', 'gravel', 'cracked_bricks',
         'mossy_bricks', 'mossy_cobble', 'chiseled', 'loose', 'mossy_loose',
         'pressure_plate', 'button', 'magma', 'spike', 'aqueduct')


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')


def loot_node(node):
    # 26.4 moved conditions and functions to registries keyed by type.
    if isinstance(node, list):
        return [loot_node(x) for x in node]
    if not isinstance(node, dict):
        return node
    if node.get('condition') == 'minecraft:match_tool' and 'minecraft:silk_touch' in str(node):
        return 'minecraft:tool/can_silk_touch'
    if node.get('condition') == 'minecraft:block_state_property':
        return {'type': 'minecraft:match_block', 'blocks': node['block'], 'state': node['properties']}
    if node.get('type') == 'minecraft:alternatives' and node['children'][0].get('conditions') == [{'condition': 'tfc:is_isolated'}]:
        # The raw block handles isolated rock removal and its intact drop in StoneRaw.tick.
        return loot_node(node['children'][1])
    out = {}
    for key, value in node.items():
        if key == '__comment__' or (key == 'name' and value == 'loot_pool'):
            continue
        if key == 'conditions':
            out['condition'] = loot_node(value[0]) if len(value) == 1 else {
                'type': 'minecraft:all_of', 'terms': loot_node(value)}
        else:
            out[{'functions': 'modifier', 'function': 'type', 'condition': 'type'}.get(key, key)] = loot_node(value)
    return out


def generate(directory):
    output = Path(directory)
    # The spike defines every face itself. Inheriting cube_all introduces unbound #all faces in 26.4.
    spike = Path('assets/tfc/models/block/rock/spike_base.json')
    model = read(UPSTREAM / 'main/resources' / spike)
    model['parent'] = 'minecraft:block/block'
    write(output / spike, model)
    directory = output / 'data'
    blocks = []
    for category in KINDS:
        for path in sorted((LOOT / category).glob('*.json')):
            name = 'rock/' + path.relative_to(LOOT).with_suffix('').as_posix()
            blocks.append(name)
            table = loot_node(read(path))
            table['random_sequence'] = 'tfc:blocks/' + name
            write(directory / 'tfc/loot_table/blocks' / (name + '.json'), table)

    assert len(blocks) == 21 * 37 + 7, 'Check stone registrations against upstream'
    (FABRIC / 'build').mkdir(exist_ok=True)
    (FABRIC / 'build/stone-ids.txt').write_text(''.join(block + '\n' for block in blocks))
    available = {'tfc:' + path for path in blocks}

    tag = Path('tfc/tags/block/can_landslide.json')
    target = directory / tag
    prior = read(target)['values'] if target.exists() else []
    write(target, {'values': prior + [v for v in read(DATA / tag)['values'] if v in available and v not in prior]})

    for kind in ('block', 'item'):
        tag = Path('tfc/tags') / kind / 'aqueducts.json'
        write(directory / tag, read(DATA / tag))

    for namespace in ('minecraft', 'c'):
        for path in sorted((DATA / namespace / 'tags').rglob('*.json')):
            if path.relative_to(DATA / namespace / 'tags').parts[0] not in ('block', 'item'):
                continue
            values = [v for v in read(path)['values'] if isinstance(v, str) and v in available]
            if values:
                target = directory / path.relative_to(DATA)
                if target.name == 'snow_layer_cannot_survive_on.json':
                    target = target.with_name('cannot_support_snow_layer.json')
                prior = read(target)['values'] if target.exists() else []
                write(target, {'values': prior + [v for v in values if v not in prior]})

    for path in sorted((DATA / 'tfc/recipe/crafting/rock').glob('*/*.json')):
        recipe = read(path)
        if recipe['result']['id'] not in available:
            continue
        if recipe['type'] == 'minecraft:crafting_shaped':
            if not all(v.get('item') in available for v in recipe['key'].values()):
                continue
            recipe['key'] = {k: v['item'] for k, v in recipe['key'].items()}
        elif recipe['type'] == 'minecraft:crafting_shapeless':
            if not all(v.get('item') in available for v in recipe['ingredients']):
                continue
            recipe['ingredients'] = [v['item'] for v in recipe['ingredients']]
        else:
            # Tool-remainder recipes depend on metal tools and TFC serializers.
            continue
        write(directory / path.relative_to(DATA), recipe)


if __name__ == '__main__':
    generate(sys.argv[1])
