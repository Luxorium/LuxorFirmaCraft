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


def finish(output, blocks, items):
    """Import transformations whose referenced blocks and extra drops exist in this port."""
    directory = Path(output) / 'data'
    available_blocks = {'tfc:' + path for path in blocks}
    available_items = {'tfc:' + path for path in items}

    def known(identifier, available):
        return identifier.startswith('minecraft:') or identifier in available

    for family in ('chisel', 'collapse', 'landslide'):
        for path in sorted((DATA / 'tfc/recipe' / family).rglob('*.json')):
            recipe = read(path)
            ingredients = recipe['ingredient']
            result = recipe.get('result')
            extra = recipe.get('item_output')
            if not isinstance(ingredients, list) or not all(known(block, available_blocks) for block in ingredients):
                continue
            if result and not known(result if isinstance(result, str) else result['Name'], available_blocks):
                continue
            if extra and not known(extra['id'], available_items):
                continue
            write(directory / path.relative_to(DATA), recipe)

    def members(tag, seen=None):
        seen = set() if seen is None else seen
        if tag in seen:
            return set()
        seen.add(tag)
        namespace, name = tag.split(':', 1)
        result = set()
        for root in (DATA, UPSTREAM / 'main/resources/data'):
            path = root / namespace / 'tags/block' / (name + '.json')
            if not path.exists():
                continue
            for entry in read(path)['values']:
                value = entry if isinstance(entry, str) else entry['id']
                if value.startswith('#'):
                    result.update(members(value[1:], seen))
                elif known(value, available_blocks):
                    result.add(value)
        return result

    for name in ('can_collapse', 'can_start_collapse', 'can_trigger_collapse', 'supports_landslide'):
        write(directory / 'tfc/tags/block' / (name + '.json'), {'values': sorted(members('tfc:' + name))})



def generate_advancements(output, blocks, items):
    """Import advancement nodes only when their criteria, references and ancestry are supported.

    Keep upstream paths, criterion keys and requirements so saved player progress remains valid.
    """
    data = Path(output) / 'data'
    source = UPSTREAM / 'main/resources/data/tfc/advancement'
    definitions = Path(output) / 'assets/tfc/items'
    defined = {path.relative_to(definitions).with_suffix('').as_posix() for path in definitions.rglob('*.json')}
    available = {'item': {'tfc:' + name for name in defined | set(items)}, 'block': {'tfc:' + name for name in blocks}}
    # Upstream names two icons that were never registered, so it cannot load these advancements or their children.
    icons = {'tfc:windmill_blade': 'tfc:windmill_blade/white', 'tfc:wood/planks/pine_loom': 'tfc:wood/loom/pine'}

    def known(value, kind):
        if not isinstance(value, str):
            return False
        if value.startswith('#'):
            name = value[1:]
            namespace, sep, path = name.partition(':')
            if not sep:
                return False
            # Vanilla tags ship with Minecraft; mod and common tags must exist in generated data.
            return namespace == 'minecraft' or (data / namespace / 'tags' / kind / (path + '.json')).is_file()
        return value.startswith('minecraft:') or value in available[kind]

    def item_predicate(predicate):
        if not isinstance(predicate, dict) or not set(predicate) <= {'items', 'count'} or 'items' not in predicate:
            return False
        values = predicate['items'] if isinstance(predicate['items'], list) else [predicate['items']]
        return bool(values) and all(known(value, 'item') for value in values)

    def entity_type(value):
        if value.startswith('#tfc:'):
            return (data / 'tfc/tags/entity_type' / (value[5:] + '.json')).is_file()
        return value.startswith('minecraft:') or (output_entities is None or value in output_entities)

    output_entities = None  # Unknown entity types fail when the game loads the advancement.

    def convert_criterion(criterion):
        trigger, conditions = criterion.get('trigger'), criterion.get('conditions', {})
        if trigger == 'minecraft:tick':
            return criterion if not conditions else None
        if trigger == 'minecraft:inventory_changed':
            return criterion if set(conditions) == {'items'} and isinstance(conditions['items'], list) and all(
                item_predicate(predicate) for predicate in conditions['items']) else None
        if trigger == 'minecraft:consume_item':
            return criterion if set(conditions) == {'item'} and item_predicate(conditions['item']) else None
        if trigger == 'minecraft:location' and set(conditions) == {'player'}:
            players = conditions['player']
            if not isinstance(players, list) or len(players) != 1:
                return None
            player = players[0]
            if set(player) != {'condition', 'entity', 'predicate'} or player['condition'] != 'minecraft:entity_properties' or player['entity'] != 'this':
                return None
            predicate = player['predicate']
            if set(predicate) != {'location'} or not isinstance(predicate['location'], dict):
                return None
            location = predicate['location']
            if set(location) == {'biomes'}:
                biome = location['biomes']
                if not isinstance(biome, str) or (biome.startswith('tfc:') and not (data / 'tfc/worldgen/biome' / (biome[4:] + '.json')).is_file()):
                    return None
            elif set(location) != {'position'}:
                return None
            # Vanilla 26.4 uses a single loot condition and namespaced entity sub-predicates.
            return {'trigger': trigger, 'conditions': {'player': {'type': 'minecraft:entity_properties',
                'entity': 'this', 'predicate': {'minecraft:location': location}}}}
        if trigger == 'minecraft:player_killed_entity' and set(conditions) == {'entity'}:
            entities = conditions['entity']
            if not isinstance(entities, list) or len(entities) != 1:
                return None
            entity = entities[0]
            if set(entity) != {'condition', 'entity', 'predicate'} or entity['condition'] != 'minecraft:entity_properties' or entity['entity'] != 'this':
                return None
            predicate = entity['predicate']
            if set(predicate) != {'type'} or not entity_type(predicate['type']):
                return None
            return {'trigger': trigger, 'conditions': {'entity': {'type': 'minecraft:entity_properties',
                'entity': 'this', 'predicate': {'minecraft:entity_type': predicate['type']}}}}
        if trigger == 'tfc:fed_animal' and set(conditions) == {'entity'} and set(conditions['entity']) == {'type'}:
            kind = conditions['entity']['type']
            return {'trigger': trigger, 'conditions': {'entity': {'minecraft:entity_type': kind}}} if entity_type(kind) else None
        if trigger in ('tfc:basin_pour', 'tfc:table_pour', 'tfc:present_day', 'tfc:full_nutrition', 'tfc:eat_rotten_food', 'tfc:full_fertilizer', 'tfc:perfectly_forged', 'tfc:lava_lamp',
                       'tfc:max_windmill', 'tfc:full_powderkeg', 'tfc:rotten_compost_kill'):
            return criterion if not conditions else None
        if trigger in ('tfc:lit', 'tfc:chiseled', 'tfc:firepit_created', 'tfc:rock_anvil') and set(conditions) == {'ingredient'}:
            ingredient = conditions['ingredient']
            values = ingredient if isinstance(ingredient, list) else [ingredient]
            return criterion if values and all(known(value, 'block') for value in values) else None
        return None

    candidates = {}
    for path in source.rglob('*.json'):
        name = path.relative_to(source).with_suffix('').as_posix()
        advancement = read(path)
        icon = advancement.get('display', {}).get('icon', {}).get('id')
        if icon in icons:
            icon = advancement['display']['icon']['id'] = icons[icon]
        if name == 'world/full_nutrition' and icon and not known(icon, 'item') and known('tfc:food/rye_bread', 'item'):
            # Sandwiches are not registered yet; the original trigger and criterion stay intact.
            advancement['display']['icon'] = {'id': 'tfc:food/rye_bread'}
            icon = 'tfc:food/rye_bread'
        if name == 'world/full_fertilizer' and icon and not known(icon, 'item'):
            # Bone meal is one of the supported fertilizer ingredients.
            advancement['display']['icon'] = {'id': 'minecraft:bone_meal'}
            icon = 'minecraft:bone_meal'
        if icon and not known(icon, 'item'):
            continue
        if not advancement.get('criteria'):
            continue
        converted = {key: convert_criterion(criterion) for key, criterion in advancement['criteria'].items()}
        if any(criterion is None for criterion in converted.values()):
            continue
        advancement['criteria'] = converted
        candidates['tfc:' + name] = advancement

    entity = {'tfc:world/fishing', 'tfc:world/advanced_fishing', 'tfc:world/greatest_hunter'}  # fishing_advancements.py
    emitted = set()
    while True:
        ready = {name for name, advancement in candidates.items() if name not in emitted
                 and ('parent' not in advancement or advancement['parent'] in emitted | entity)}
        if not ready:
            break
        for name in sorted(ready):
            advancement = candidates[name]
            advancement.pop('__comment__', None)
            display = advancement.get('display', {})
            if 'parent' in advancement:
                display.pop('background', None)
            elif 'background' in display:
                # ResourceTexture adds textures/ and .png when it resolves the asset.
                namespace, sep, path = display['background'].rpartition(':')
                if path.startswith('textures/') and path.endswith('.png'):
                    display['background'] = namespace + sep + path.removeprefix('textures/').removesuffix('.png')
            write(data / 'tfc/advancement' / (name[4:] + '.json'), advancement)
        emitted.update(ready)
    missing = {'tfc:' + path.relative_to(source).with_suffix('').as_posix() for path in source.rglob('*.json')} - emitted
    if missing - entity:
        raise ValueError(f'Advancements not converted: {sorted(missing - entity)}')
    return emitted
