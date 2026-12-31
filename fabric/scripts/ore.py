"""Convert TFC ore and panning loot, mining tags and pan model stages for 26.4.1."""

import shutil
import sys
from pathlib import Path

from stone import DATA, FABRIC, UPSTREAM, loot_node, read, write

SOURCE = UPSTREAM / 'main/resources'
TABLES = SOURCE / 'data/tfc/loot_table'


def pan_model(stages):
    full, half, result = ({'type': 'minecraft:model', 'model': model.replace('tfc:item/pan/', 'tfc:item/ore_pan/')} for model in stages)
    return {
        'type': 'minecraft:condition',
        'property': 'minecraft:using_item',
        'on_false': full,
        'on_true': {
            'type': 'minecraft:range_dispatch',
            'property': 'minecraft:use_duration',
            'fallback': full,
            'entries': [
                {'threshold': 20, 'model': half},
                {'threshold': 60, 'model': result}
            ]
        }
    }


def tools(directory):
    data = directory / 'data'
    write(data / 'tfc/tags/item/metal_tool_repair_materials.json', {'values': []})
    for tool in ('propick', 'chisel', 'scythe'):
        tag = Path(f'tfc/tags/block/mineable/{tool}.json')
        write(data / tag, read(DATA / tag))
    ids = set()
    for path in sorted((DATA / 'tfc/recipe/crafting/metal').glob('*/*.json')):
        if path.parent.name not in ('axe', 'chisel', 'hammer', 'hoe', 'javelin', 'knife', 'mace', 'pickaxe',
                                    'propick', 'saw', 'scythe', 'shovel', 'sword'):
            continue
        recipe = read(path)
        ids.update((recipe['key']['X']['item'], recipe['result']['stack']['id']))
        # The tool assembly recipe takes the forging bonus from the first slot of the trimmed input.
        assert recipe['pattern'] == ['X', 'S']
        assert recipe['result']['modifiers'] == [{'type': 'tfc:copy_forging_bonus'}]
        assert recipe['key']['S'] == {'tag': 'c:rods/wooden'}
        write(data / path.relative_to(DATA), {
            'type': 'tfc:tool_assembly',
            'category': 'equipment',
            'pattern': recipe['pattern'],
            'key': {'S': '#c:rods/wooden', 'X': recipe['key']['X']['item']},
            'result': recipe['result']['stack']
        })

    assert len(ids) == 13 * 9 * 2
    (FABRIC / 'build').mkdir(exist_ok=True)
    (FABRIC / 'build/tool-ids.txt').write_text(''.join(item.removeprefix('tfc:') + '\n' for item in sorted(ids)))
    return ids


def block_atlas(directory):
    # 26.4 separates item and block sprites. A baked model may only use one atlas.
    assets = directory / 'assets/tfc'
    source = SOURCE / 'assets/tfc'

    def convert(model, destination):
        data = read(model)
        for key, name in data.get('textures', {}).items():
            if name.startswith('tfc:item/'):
                texture = Path('textures', name[4:] + '.png')
                new = name.replace('tfc:item/', 'tfc:block/ore_items/')
                target = assets / 'textures' / (new[4:] + '.png')
                if not target.exists():
                    target.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copyfile(source / texture, target)
                data['textures'][key] = new
        if data.get('parent', '').startswith('tfc:item/pan/'):
            data['parent'] = data['parent'].replace('tfc:item/pan/', 'tfc:item/ore_pan/')
        write(destination, data)

    ground = Path('models/block/groundcover')
    names = [p.stem.removeprefix('small_') for p in (source / 'blockstates/ore').glob('small_*.json')]
    for name in [*names, 'pumice']:
        path = ground / (name + '.json')
        convert(source / path, assets / path)
    pan = source / 'models/item/pan'
    for path in pan.rglob('*.json'):
        if path.stem not in ('empty', 'filled'):
            convert(path, assets / 'models/item/ore_pan' / path.relative_to(pan))


def sounds(directory):
    assets = directory / 'assets/tfc'
    upstream = SOURCE / 'assets/tfc'
    events = read(assets / 'sounds.json') if (assets / 'sounds.json').exists() else {}
    for key, value in read(upstream / 'sounds.json').items():
        if key.startswith('block.charcoal.') or key == 'item.pan.use':
            events[key] = value
    write(assets / 'sounds.json', events)
    folder = 'sounds/block/charcoal'
    shutil.copytree(upstream / folder, assets / folder, dirs_exist_ok=True)
    write(directory / 'data/tfc/block_sound_set/charcoal.json', {
        f'{event}_sound': f'tfc:block.charcoal.{event}' for event in ('break', 'fall', 'hit', 'place', 'step')
    })


def generate(directory):
    directory = Path(directory)
    tool_ids = tools(directory)
    block_atlas(directory)
    sounds(directory)
    blocks = ['halite', 'bituminous_coal', 'lignite', 'groundcover/pumice', 'groundcover/obsidian_shard']
    for folder in ('ore', 'deposit'):
        for file in sorted((TABLES / 'blocks' / folder).rglob('*.json')):
            blocks.append(file.relative_to(TABLES / 'blocks').with_suffix('').as_posix())
    assert len(blocks) == (53 + 4) * 21 + 12 + 5, 'Check ore registrations against upstream'
    (FABRIC / 'build').mkdir(exist_ok=True)
    (FABRIC / 'build/ore-ids.txt').write_text(''.join(name + '\n' for name in blocks))
    loot = directory / 'data/tfc/loot_table'
    for name in blocks:
        table = loot_node(read(TABLES / 'blocks' / (name + '.json')))
        table['random_sequence'] = 'tfc:blocks/' + name
        write(loot / 'blocks' / (name + '.json'), table)

    items = directory / 'assets/tfc/items'
    write(items / 'pan/filled.json', {'model': {'type': 'minecraft:model', 'model': 'tfc:item/pan/empty'}})
    for descriptor in sorted((DATA / 'tfc/tfc/deposit').glob('*/*.json')):
        deposit = read(descriptor)
        path = deposit['loot_table'].removeprefix('tfc:') + '.json'
        table = read(TABLES / path)
        # The extra sluice-only roll must never be available to a hand pan.
        alternatives = table['pools'][0]['entries'][0]
        alternatives['children'] = [entry for entry in alternatives['children']
                                    if {'condition': 'tfc:is_sluice'} not in entry['conditions']]
        write(loot / path, loot_node(table))
        write(items / 'pan' / descriptor.parent.name / descriptor.name,
              {'model': pan_model(deposit['model_stages'])})

    for metal in ('copper', 'silver', 'gold', 'tin'):
        texture = Path(f'assets/tfc/textures/block/metal/smooth/{metal}.png')
        (directory / texture).parent.mkdir(parents=True, exist_ok=True)
        (directory / texture).write_bytes((SOURCE / texture).read_bytes())

    available = {'tfc:' + name for name in blocks} | set(read(DATA / 'tfc/tags/item/ore_pieces.json')['values'])
    available.update(tool_ids)
    available.update('#c:tools/' + tool for tool in ('hammer', 'saw', 'scythe', 'chisel', 'knife'))
    available.update(('tfc:powder/salt', '#c:ores', '#c:tools/propick'))
    for namespace in ('minecraft', 'c', 'tfc'):
        for path in sorted((DATA / namespace / 'tags').rglob('*.json')):
            if path.relative_to(DATA / namespace / 'tags').parts[0] not in ('block', 'item'):
                continue
            values = [v for v in read(path)['values'] if isinstance(v, str) and (v in available or v.startswith('#c:ores/'))]
            if values:
                target = directory / 'data' / path.relative_to(DATA)
                prior = read(target)['values'] if target.exists() else []
                write(target, {'values': prior + [v for v in dict.fromkeys(values) if v not in prior]})

    # Combat classification uses upstream tag composition. Optional references let
    # the port load while other tool families are still being registered.
    for name in ('piercing', 'slashing', 'crushing'):
        for registry, prefix in (('item', 'deals_'), ('damage_type', 'is_')):
            path = Path(f'tfc/tags/{registry}/{prefix}{name}' + ('_damage' if registry == 'item' else '') + '.json')
            source = DATA / path
            values = read(source)['values']
            if registry == 'damage_type' and name == 'piercing':
                values.append('minecraft:spear')
            write(directory / 'data' / path, {'values': [{'id': value, 'required': False} for value in values]})
    for name, item in (('bow', 'bow'), ('crossbow', 'crossbow'), ('shield', 'shield'),
                       ('fishing_rod', 'fishing_rod'), ('shear', 'shears')):
        path = directory / f'data/c/tags/item/tools/{name}.json'
        values = read(path)['values'] if path.exists() else []
        item = 'minecraft:' + item
        if item not in values:
            write(path, {'values': [*values, item]})


if __name__ == '__main__':
    generate(sys.argv[1])
