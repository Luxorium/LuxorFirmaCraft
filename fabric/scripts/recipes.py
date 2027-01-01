"""Merge compatible upstream datapack tags and ordinary crafting recipes.

Custom recipes stay with their respective mechanics. This finishing pass never
replaces recipes or loot produced by those mechanics.
"""

import json
import hashlib
import math
from zipfile import ZipFile
from pathlib import Path

FABRIC = Path(__file__).resolve().parents[1]
SOURCE = FABRIC.parent / 'src'
DATA = SOURCE / 'generated/resources/data'
MAIN = SOURCE / 'main/resources/data'


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')


def manifests(*groups):
    values = set()
    for group in groups:
        path = FABRIC / 'build' / (group + '-ids.txt')
        values.update('tfc:' + name for name in path.read_text(encoding='utf-8').splitlines() if name)
    return values


def entry_id(value):
    return value if isinstance(value, str) else value['id']


TAG_RENAMES = {
    'minecraft/tags/block/snow_layer_cannot_survive_on.json': 'minecraft/tags/block/cannot_support_snow_layer.json',
    'minecraft/tags/block/snow_layer_can_survive_on.json': 'minecraft/tags/block/support_override_snow_layer.json',
    'minecraft/tags/block/bamboo_plantable_on.json': 'minecraft/tags/block/supports_bamboo.json',
}


def tag_target(relative):
    return Path(TAG_RENAMES.get(relative.as_posix(), relative.as_posix()))


def vanilla_jar():
    # Loom's resolved game is the authority for this workspace's target version.
    props = dict(line.strip().split('=', 1) for line in (FABRIC / 'gradle.properties').read_text().splitlines() if '=' in line and not line.lstrip().startswith('#'))
    version = props['minecraft_version']
    paths = (Path.home() / '.gradle/caches/fabric-loom' / version / 'minecraft-merged.jar',
             Path.home() / '.local/share/PrismLauncher/libraries/com/mojang/minecraft' / version / ('minecraft-' + version + '-client.jar'))
    for jar in paths:
        if jar.is_file():
            return jar
    return None


def vanilla_resources():
    jar = vanilla_jar()
    if jar:
        with ZipFile(jar) as archive:
            return set(archive.namelist())
    # Unknown references remain optional if the game dependency has not yet
    # been resolved. This keeps generation usable before the first Loom run.
    return set()


def registry_kind(relative):
    parts = relative.parts
    return '/'.join(parts[2:4]) if parts[2] == 'worldgen' else parts[2]


def target_identifier(name, kind):
    if kind == "fluid" and name in ("minecraft:flowing_water", "minecraft:flowing_lava"):
        # 26.4 stores source and flowing levels in the same fluid.
        return name.replace("flowing_", "")
    if not name.startswith('#') or not name.startswith('#minecraft:'):
        return name
    path = Path('minecraft/tags') / kind / (name[len('#minecraft:'):] + '.json')
    renamed = tag_target(path)
    return '#minecraft:' + renamed.relative_to(Path('minecraft/tags') / kind).with_suffix('').as_posix()


def merge_tags(output, items, blocks):
    sources = [(root, source) for root in (MAIN, DATA) for source in sorted(root.glob('*/tags/**/*.json'))]
    known_tags = {tag_target(source.relative_to(root)).as_posix() for root, source in sources}
    for f in (output / 'data').glob('*/tags/**/*.json'):
        known_tags.add(f.relative_to(output / 'data').as_posix())
    game = vanilla_resources()
    known_tags.update(name.removeprefix('data/') for name in game if name.startswith('data/') and '/tags/' in name)
    from liquids import COLORS as LIQUIDS
    from fishes import NAMES as FISH
    fluids = {'minecraft:water', 'minecraft:lava', 'minecraft:milk',
              'tfc:river_water', 'tfc:salt_water', 'tfc:flowing_salt_water'}
    fluids.update('tfc:' + prefix + name for name in LIQUIDS for prefix in ('', 'flowing_'))
    metals = output / 'tfc/metals.json'
    if metals.is_file():
        fluids.update('tfc:metal/' + prefix + name for name in read(metals)['heat'] for prefix in ('', 'flowing_'))
    entities = {'tfc:bison', 'tfc:donkey', 'tfc:falling_block'} | {'tfc:' + name for name in FISH}
    prefix = 'data/minecraft/loot_table/entities/'
    entities.update('minecraft:' + f[len(prefix):-5] for f in game if f.startswith(prefix) and f.endswith('.json'))
    registries = {'item': items, 'block': blocks, 'fluid': fluids, 'entity_type': entities}
    for kind, prefix in (('item', 'assets/minecraft/items/'), ('block', 'assets/minecraft/blockstates/')):
        registries[kind] = set(registries[kind]) | {'minecraft:' + f[len(prefix):-5] for f in game if f.startswith(prefix) and f.endswith('.json')}
    def available(name, kind):
        if name.startswith('#'):
            namespace, path = (name[1:].split(':', 1) if ':' in name else ('minecraft', name[1:]))
            return (Path(namespace) / 'tags' / kind / (path + '.json')).as_posix() in known_tags
        if name in registries.get(kind, set()): return True
        namespace, path = (name.split(':', 1) if ':' in name else ('minecraft', name))
        resource = f'data/{namespace}/{kind}/{path}.json'
        return resource in game or (output / resource).is_file()
    count = 0
    for root, source in sources:
        relative = tag_target(source.relative_to(root))
        # world_entries writes these to the live 26.4 registries, retaining required references.
        if relative.parts[2:4] in {('worldgen', 'configured_feature'), ('worldgen', 'placed_feature'), ('worldgen', 'configured_carver')}:
            continue
        kind = registry_kind(relative)
        target = output / 'data' / relative
        incoming = read(source)
        current = read(target) if target.exists() else {'values': []}
        if incoming.get('replace'):
            current = {'replace': True, 'values': []}
        seen = {entry_id(value): index for index, value in enumerate(current['values'])}
        for value in incoming.get('values', []):
            original = entry_id(value)
            name = target_identifier(original, kind)
            explicit_optional = isinstance(value, dict) and value.get('required') is False
            if name in seen:
                index = seen[name]
                if not explicit_optional and available(name, kind): current['values'][index] = name
                continue
            seen[name] = len(current['values'])
            if explicit_optional or not available(name, kind):
                current['values'].append({'id': name, 'required': False})
            else:
                current['values'].append(name)
        if incoming.get('remove'):
            removed = current.setdefault('fabric:remove', [])
            seen_remove = {entry_id(value) for value in removed}
            for value in incoming['remove']:
                name = target_identifier(entry_id(value), kind)
                if name in seen_remove: continue
                seen_remove.add(name)
                explicit_optional = isinstance(value, dict) and value.get('required') is False
                removed.append({'id': name, 'required': False} if explicit_optional or not available(name, kind) else name)
        write(target, current)
        count += 1
    for name, values in RETIRED_TAGS.items():
        target = output / 'data' / name
        current = read(target)
        present = {entry_id(value) for value in current['values']}
        current['values'] = [value for value in values if value not in present] + current['values']
        write(target, current)
    restore_tag_members(output)
    return count


def restore_tag_members(output):
    # Several 1.21.1 tag relationships no longer exist on 26.4.
    def extend(name, values, key='values'):
        target = output / 'data' / (name + '.json')
        tag = read(target) if target.is_file() else {'values': []}
        current = tag.setdefault(key, [])
        known = {entry_id(v) for v in current}
        current.extend(v for v in values if v not in known)
        write(target, tag)

    for kind in ('item', 'block'):
        extend('minecraft/tags/' + kind + '/flowers', ['#minecraft:tall_flowers'])
        extend('minecraft/tags/' + kind + '/dirt', [
            'minecraft:moss_block', 'minecraft:muddy_mangrove_roots', 'minecraft:mycelium', 'minecraft:podzol'])
    for size in ('flowers', 'small_flowers', 'tall_flowers'):
        extend('minecraft/tags/item/bee_food', read(DATA / ('minecraft/tags/item/' + size + '.json'))['values'])
    extend('tfc/tags/item/chicken_food', ['minecraft:pitcher_pod'], 'fabric:remove')
    extend('c/tags/item/stones', ['minecraft:' + stone for stone in
           ('andesite', 'deepslate', 'diorite', 'granite', 'stone', 'tuff')])
    extend('c/tags/item/tools/spear', ['minecraft:trident'])
    extend('minecraft/tags/block/mineable/axe', ['#minecraft:saplings'])
    extend('minecraft/tags/block/mineable/pickaxe', [entry_id(v) for v in
           read(output / 'data/minecraft/tags/block/mineable/shovel.json')['values']
           if entry_id(v).startswith('tfc:mud_bricks/') and entry_id(v).endswith('_wall')])
    extend('minecraft/tags/block/sword_efficient', ['#minecraft:crops', '#minecraft:small_flowers', '#minecraft:saplings'])


# Vanilla tags that the game no longer has, but which TFC adds to and its add-ons refer to.
RETIRED_TAGS = {'minecraft/tags/block/overworld_carver_replaceables.json': [
    '#minecraft:base_stone_overworld', '#minecraft:dirt', '#minecraft:sand', '#minecraft:terracotta', '#minecraft:iron_ores',
    '#minecraft:copper_ores', 'minecraft:gravel', 'minecraft:suspicious_gravel', 'minecraft:sandstone', 'minecraft:red_sandstone',
    'minecraft:calcite', 'minecraft:snow', 'minecraft:packed_ice', 'minecraft:raw_iron_block', 'minecraft:raw_copper_block']}


# These vanilla items are used by upstream recipes and retain their 26.4 IDs.
VANILLA_ITEMS = frozenset('minecraft:' + item for item in (
    'air', 'bone', 'brick', 'bucket', 'clay_ball', 'coal', 'copper_ingot',
    'diamond', 'egg', 'emerald', 'feather', 'flint', 'glass_bottle', 'glass_pane', 'gold_ingot',
    'iron_ingot', 'lapis_lazuli', 'leather', 'leather_horse_armor', 'paper', 'redstone', 'stick',
    'string', 'sugar', 'wheat', 'wheat_seeds',
    'disc_fragment_5', 'music_disc_5', 'music_disc_11', 'music_disc_creator',
    'music_disc_creator_music_box', 'music_disc_pigstep', 'music_disc_precipice', 'music_disc_relic',
))


# Conventional tags of vanilla items that Fabric API supplies at runtime.
PLATFORM_TAGS = frozenset(['c:dusts/redstone'] + ['c:dyes/' + color for color in ('white', 'orange', 'magenta', 'light_blue',
    'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black')])


def populated_tag(output, tag, items, visiting):
    if tag in PLATFORM_TAGS:
        return True
    if tag in visiting or ':' not in tag:
        return False
    namespace, name = tag.split(':', 1)
    path = output / 'data' / namespace / 'tags/item' / (name + '.json')
    if not path.is_file():
        return False
    visiting = visiting | {tag}
    for entry in read(path).get('values', []):
        value = entry_id(entry)
        if value.startswith('#'):
            if populated_tag(output, value[1:], items, visiting):
                return True
        elif value in items or value in VANILLA_ITEMS:
            return True
    return False


def union_ingredient(parts, output):
    converted = []
    for part in parts:
        if isinstance(part, list):
            converted.extend(part)
        elif isinstance(part, str):
            converted.append(part)
        else:
            return None
    if not converted:
        return None
    if all(not part.startswith('#') for part in converted):
        return converted
    # A tag keeps mixed item/tag unions live when datapacks extend a source tag.
    key = hashlib.sha256(json.dumps(converted, separators=(',', ':')).encode()).hexdigest()[:16]
    path = output / 'data/tfc/tags/item/recipe_union' / (key + '.json')
    if not path.exists():
        write(path, {'values': converted})
    return '#tfc:recipe_union/' + key


def ingredient(value, output, items):
    if isinstance(value, list):
        return union_ingredient([ingredient(part, output, items) for part in value], output)
    if not isinstance(value, dict) or len(value) != 1:
        return None
    if 'item' in value:
        name = value['item']
        return name if name in items or name in VANILLA_ITEMS else None
    if 'tag' in value and populated_tag(output, value['tag'], items, set()):
        return '#' + value['tag']
    return None


SIMPLE_MODIFIERS = frozenset('tfc:' + name for name in (
    'copy_input', 'copy_food', 'copy_oldest_food', 'copy_heat', 'copy_forging_bonus',
    'reset_food', 'empty_bowl', 'crafting_remainder', 'damage_crafting_remainder',
    'remove_dye', 'round_creation_date', 'add_glass', 'add_powder', 'flower_cutting', 'add_bait_to_rod',
))
DYE_COLORS = frozenset(('white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink',
    'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black'))


def meal_modifier(mod, items):
    if set(mod) != {'type', 'food', 'portions'} or not isinstance(mod['food'], dict) or not isinstance(mod['portions'], list):
        return False
    food = mod['food']
    if set(food) != {'hunger', 'water', 'saturation', 'decay_modifier'}:
        return False
    if any(type(value) not in (int, float) or not math.isfinite(value) for value in food.values()):
        return False
    for portion in mod['portions']:
        if not isinstance(portion, dict) or set(portion) - {'ingredient', 'nutrient_modifier', 'water_modifier', 'saturation_modifier'}:
            return False
        if any(type(portion[key]) not in (int, float) or not math.isfinite(portion[key]) for key in ('nutrient_modifier', 'water_modifier', 'saturation_modifier') if key in portion):
            return False
        if 'ingredient' in portion:
            part = portion['ingredient']
            if not isinstance(part, dict) or set(part) != {'item'} or part['item'] not in items | VANILLA_ITEMS:
                return False
    return True


def provider(value, items, require_stack, allow_copy=False):
    if not isinstance(value, dict):
        return False
    if 'modifiers' not in value:
        stack = value
        modifiers = []
    else:
        if set(value) - {'stack', 'modifiers'} or not isinstance(value['modifiers'], list):
            return False
        stack = value.get('stack')
        modifiers = value['modifiers']
    def valid_stack(stack):
        return (isinstance(stack, dict) and set(stack) <= {'id', 'count'}
            and stack.get('id') in items | VANILLA_ITEMS
            and type(stack.get('count', 1)) is int and stack.get('count', 1) > 0)
    if (stack is None and require_stack and (not allow_copy or not modifiers or not isinstance(modifiers[0], dict) or modifiers[0].get('type') not in ('tfc:copy_input', 'tfc:empty_bowl', 'tfc:crafting_remainder', 'tfc:remove_dye', 'tfc:flower_cutting'))) or (stack is not None and not valid_stack(stack)):
        return False
    for mod in modifiers:
        if not isinstance(mod, dict):
            return False
        kind = mod.get('type')
        if kind in SIMPLE_MODIFIERS and set(mod) == {'type'}:
            continue
        if kind in ('tfc:add_trait', 'tfc:remove_trait') and set(mod) == {'type', 'trait'} and isinstance(mod['trait'], str):
            continue
        if kind == 'tfc:dye_leather' and set(mod) == {'type', 'color'} and mod['color'] in DYE_COLORS:
            continue
        if kind == 'tfc:add_heat' and set(mod) == {'type', 'temperature'} and type(mod['temperature']) in (int, float):
            continue
        if kind == 'tfc:chance' and set(mod) == {'type', 'chance'} and type(mod['chance']) in (int, float) and abs(mod['chance']) < float('inf'):
            continue
        if kind == 'tfc:meal' and meal_modifier(mod, items):
            continue
        if kind == 'tfc:extra_products' and set(mod) == {'type', 'stack'} and valid_stack(mod['stack']):
            continue
        return False
    return True


def supported_condition(value):
    if isinstance(value, list):
        return bool(value) and all(supported_condition(part) for part in value)
    if not isinstance(value, dict):
        return isinstance(value, str)
    kind = value.get('type')
    if kind is None:
        return set(value) in ({'item'}, {'tag'}) and isinstance(next(iter(value.values())), str)
    if kind in ('tfc:and', 'tfc:or', 'neoforge:compound'):
        return set(value) == {'type', 'children'} and isinstance(value['children'], list) and supported_condition(value['children'])
    if kind in ('tfc:not_rotten', 'tfc:rotten'):
        return set(value) == {'type'}
    if kind in ('tfc:has_trait', 'tfc:lacks_trait'):
        return set(value) == {'type', 'trait'} and isinstance(value['trait'], str)
    if kind == 'tfc:heat':
        return (set(value) <= {'type', 'min', 'max'} and ('min' in value or 'max' in value)
            and all(type(value[key]) in (int, float) and 0 <= value[key] < float('inf') for key in ('min', 'max') if key in value))
    if kind == 'tfc:fluid_content':
        fluid = value.get('fluid')
        return (set(value) == {'type', 'fluid'} and isinstance(fluid, dict)
            and set(fluid) == {'fluid', 'amount'} and isinstance(fluid['fluid'], str)
            and type(fluid['amount']) is int and fluid['amount'] > 0)
    return False


def crafting_ingredient(value, output, items):
    if isinstance(value, dict) and value.get('type') == 'tfc:fluid_content' and supported_condition(value):
        # Include the live port's fluid-storage item families and conventional
        # buckets. Addons can extend this tag with other FluidStorage items.
        path = output / 'data/tfc/tags/item/crafting_fluid_candidates.json'
        if not path.exists():
            def container(name):
                return (name in ('minecraft:bucket', 'minecraft:potion', 'tfc:ceramic/jug')
                    or name.startswith(('tfc:bucket/', 'tfc:ceramic/', 'tfc:metal/lamp/'))
                    or name.startswith('minecraft:') and name.endswith('_bucket')
                    or name.startswith('tfc:') and name.endswith('_glass_bottle'))
            values = [{'id': '#c:buckets', 'required': False}]
            values.extend({'id': name, 'required': False} for name in sorted(items) if container(name))
            write(path, {'values': values})
        return '#tfc:crafting_fluid_candidates', True
    converted = ingredient(value, output, items)
    if converted is not None:
        return converted, False
    # An AND is safely narrowed by any one of its item or tag operands. The
    # original predicate is checked against the corresponding slot at runtime.
    if isinstance(value, dict) and supported_condition(value):
        if value.get('type') == 'tfc:and':
            for child in value['children']:
                converted, _ = crafting_ingredient(child, output, items)
                if converted is not None:
                    return converted, True
        elif value.get('type') in ('tfc:or', 'neoforge:compound'):
            converted = [crafting_ingredient(child, output, items)[0] for child in value['children']]
            broad = union_ingredient(converted, output)
            if broad is not None:
                return broad, True
    return None, False


def shrink(pattern):
    occupied = [(y, x) for y, row in enumerate(pattern) for x, char in enumerate(row) if char != ' ']
    if not occupied:
        return []
    left, right = min(x for _, x in occupied), max(x for _, x in occupied)
    top, bottom = min(y for y, _ in occupied), max(y for y, _ in occupied)
    return [row[left:right + 1] for row in pattern[top:bottom + 1]]


def crafting(output, items, root='tfc/recipe'):
    game = vanilla_resources()
    items = items | {'minecraft:' + name[len('assets/minecraft/items/'):-5] for name in game if name.startswith('assets/minecraft/items/') and name.endswith('.json')}
    count = 0
    for source in sorted((DATA / root).rglob('*.json')):
        target = output / 'data' / source.relative_to(DATA)
        if target.exists():
            continue
        if ('crafting/wood/lumber/' in source.as_posix()
                and (output / 'data/tfc/recipe/wood/sawing.json').exists()):
            continue
        data = read(source)
        recipe_type = data.get('type')
        if recipe_type not in ('minecraft:crafting_shaped', 'minecraft:crafting_shapeless', 'tfc:advanced_shaped_crafting', 'tfc:advanced_shapeless_crafting'):
            continue
        advanced = recipe_type.startswith('tfc:advanced_')
        if advanced:
            if not provider(data.get('result'), items, True, recipe_type == 'tfc:advanced_shapeless_crafting'):
                continue
            if 'remainder' in data and not provider(data['remainder'], items, False):
                continue
        else:
            result = data.get('result', {})
            if set(result) != {'id', 'count'} or result['id'] not in items | VANILLA_ITEMS:
                continue
        conditions = []
        vanilla = not advanced
        if recipe_type.endswith('shaped') or recipe_type.endswith('shaped_crafting'):
            pattern = shrink(data['pattern'])
            if not pattern:
                continue
            if advanced:
                row, column = data.get('input_row', 0), data.get('input_column', 0)
                if not (0 <= row < len(pattern) and 0 <= column < len(pattern[row]) and pattern[row][column] != ' '):
                    continue
            converted = {}
            rejected = False
            for key, value in data['key'].items():
                broad, dynamic = crafting_ingredient(value, output, items)
                if broad is None:
                    rejected = True
                    break
                converted[key] = broad
                if dynamic:
                    for row, line in enumerate(pattern):
                        for column, char in enumerate(line):
                            if char == key:
                                conditions.append({'index': row * len(line) + column, 'ingredient': value})
            if rejected:
                continue
            data['key'] = converted
        else:
            converted = []
            for index, value in enumerate(data['ingredients']):
                broad, dynamic = crafting_ingredient(value, output, items)
                if broad is None:
                    break
                converted.append(broad)
                if dynamic:
                    conditions.append({'index': index, 'ingredient': value})
            if len(converted) != len(data['ingredients']):
                continue
            data['ingredients'] = converted
            if advanced and 'primary_ingredient' in data:
                source_primary = data['primary_ingredient']
                primary, dynamic_primary = crafting_ingredient(source_primary, output, items)
                if primary is None:
                    continue
                data['primary_ingredient'] = primary
                if dynamic_primary:
                    data['tfc_primary_condition'] = {'index': 0, 'ingredient': source_primary}
        if conditions:
            data['tfc_conditions'] = conditions
            if vanilla:
                if recipe_type == 'minecraft:crafting_shaped':
                    data['type'] = 'tfc:advanced_shaped_crafting'
                    row, column = next((row, column) for row, line in enumerate(pattern) for column, char in enumerate(line) if char != ' ')
                    data['input_row'], data['input_column'] = row, column
                else:
                    data['type'] = 'tfc:advanced_shapeless_crafting'
                    # Vanilla has no designated input. Keep its first ingredient, including any component check.
                    data['primary_ingredient'] = converted[0]
                    if conditions[0]['index'] == 0:
                        data['tfc_primary_condition'] = conditions[0]
        write(target, data)
        count += 1
    return count


class UnsupportedLoot(ValueError):
    pass


def require_keys(value, allowed, description):
    if not isinstance(value, dict) or set(value) - set(allowed):
        raise UnsupportedLoot('unknown ' + description + ' fields: ' + repr(sorted(set(value) - set(allowed)) if isinstance(value, dict) else value))


def loot_number(value):
    if type(value) in (int, float) and math.isfinite(value): return value
    require_keys(value, ('type', 'min', 'max'), 'number provider')
    if value.get('type') != 'minecraft:uniform' or 'min' not in value or 'max' not in value:
        raise UnsupportedLoot('unsupported number provider ' + repr(value.get('type')))
    return {'type': 'minecraft:uniform', 'min': loot_number(value['min']), 'max': loot_number(value['max'])}


def loot_condition(value, blocks):
    if not isinstance(value, dict) or not isinstance(value.get('condition'), str):
        raise UnsupportedLoot('malformed loot condition')
    kind = value['condition']
    if kind == 'minecraft:survives_explosion':
        require_keys(value, ('condition',), kind)
        return {'type': kind}
    if kind == 'tfc:not_predated':
        require_keys(value, ('condition',), kind)
        # Upstream: player attackers always qualify; other attackers qualify
        # only when they belong to neither predator tag. A missing attacker
        # does not match either entity predicate, and therefore also qualifies.
        def attacker(entity_type):
            return {'type': 'minecraft:entity_properties', 'entity': 'attacker',
                    'predicate': {'minecraft:entity_type': entity_type}}
        return {'type': 'minecraft:any_of', 'terms': [
            attacker('minecraft:player'),
            {'type': 'minecraft:inverted', 'term': {'type': 'minecraft:any_of',
                'terms': [attacker('#tfc:land_predators'), attacker('#tfc:ocean_predators')]}}]}
    if kind == 'minecraft:block_state_property':
        require_keys(value, ('condition', 'block', 'properties'), kind)
        if value.get('block') not in blocks or not isinstance(value.get('properties'), dict):
            raise UnsupportedLoot('unknown block in block-state predicate: ' + str(value.get('block')))
        return {'type': 'minecraft:match_block', 'blocks': value['block'], 'state': value['properties']}
    if kind == 'minecraft:match_tool':
        require_keys(value, ('condition', 'predicate'), kind)
        silk = {'predicates': {'minecraft:enchantments': [{'enchantments': 'minecraft:silk_touch', 'levels': {'min': 1}}]}}
        if value.get('predicate') != silk:
            raise UnsupportedLoot('unsupported match_tool predicate')
        return {'type': kind, 'predicate': silk}
    if kind in ('minecraft:all_of', 'minecraft:any_of'):
        require_keys(value, ('condition', 'terms'), kind)
        if not isinstance(value.get('terms'), list) or not value['terms']:
            raise UnsupportedLoot('malformed ' + kind)
        return {'type': kind, 'terms': [loot_condition(term, blocks) for term in value['terms']]}
    if kind == 'minecraft:inverted':
        require_keys(value, ('condition', 'term'), kind)
        return {'type': kind, 'term': loot_condition(value['term'], blocks)}
    if kind == 'minecraft:random_chance':
        require_keys(value, ('condition', 'chance'), kind)
        return {'type': kind, 'chance': loot_number(value['chance'])}
    raise UnsupportedLoot('unsupported loot condition ' + kind)


def loot_conditions(values, blocks):
    if not isinstance(values, list): raise UnsupportedLoot('conditions must be a list')
    terms = [loot_condition(value, blocks) for value in values]
    return None if not terms else terms[0] if len(terms) == 1 else {'type': 'minecraft:all_of', 'terms': terms}


def loot_modifier(value, blocks):
    if not isinstance(value, dict) or not isinstance(value.get('function'), str):
        raise UnsupportedLoot('malformed loot function')
    kind = value['function']
    common = ('function', 'conditions')
    if kind == 'minecraft:set_count':
        require_keys(value, common + ('count', 'add'), kind)
        result = {'type': kind, 'count': loot_number(value['count'])}
        if 'add' in value: result['add'] = value['add']
    elif kind == 'minecraft:explosion_decay':
        require_keys(value, common, kind)
        result = {'type': kind}
    elif kind == 'minecraft:copy_components':
        require_keys(value, common + ('source', 'include', 'exclude'), kind)
        if value.get('source') != 'block_entity' or any(x != 'minecraft:custom_name' for x in value.get('include', [])) or 'exclude' in value:
            raise UnsupportedLoot('unsupported copy_components data')
        result = {'type': kind, 'source': 'block_entity', 'include': value.get('include', [])}
    else: raise UnsupportedLoot('unsupported loot function ' + kind)
    if 'conditions' in value:
        condition = loot_conditions(value['conditions'], blocks)
        if condition is not None: result['condition'] = condition
    return result


def loot_entry(value, items, blocks):
    if not isinstance(value, dict): raise UnsupportedLoot('malformed loot entry')
    kind = value.get('type')
    common = ('type', 'weight', 'quality', 'conditions', 'functions')
    if kind == 'minecraft:item':
        require_keys(value, common + ('name',), kind)
        if value.get('name') not in items: raise UnsupportedLoot('unavailable loot item ' + str(value.get('name')))
        result = {'type': kind, 'name': value['name']}
    elif kind == 'minecraft:alternatives':
        require_keys(value, common + ('children',), kind)
        if not isinstance(value.get('children'), list) or not value['children']: raise UnsupportedLoot('empty alternatives')
        result = {'type': kind, 'children': [loot_entry(child, items, blocks) for child in value['children']]}
    else: raise UnsupportedLoot('unsupported loot entry ' + str(kind))
    for key in ('weight', 'quality'):
        if key in value: result[key] = value[key]
    if 'conditions' in value:
        condition = loot_conditions(value['conditions'], blocks)
        if condition is not None: result['condition'] = condition
    if 'functions' in value:
        modifiers = [loot_modifier(function, blocks) for function in value['functions']]
        if modifiers: result['modifier'] = modifiers[0] if len(modifiers) == 1 else modifiers
    return result


def convert_loot(data, items, blocks):
    require_keys(data, ('__comment__', 'type', 'pools', 'random_sequence'), 'table')
    if data.get('type') not in ('minecraft:block', 'minecraft:entity') or not isinstance(data.get('pools'), list):
        raise UnsupportedLoot('unsupported loot table type ' + str(data.get('type')))
    result = {'type': data['type'], 'pools': []}
    if 'random_sequence' in data: result['random_sequence'] = data['random_sequence']
    for pool in data['pools']:
        require_keys(pool, ('name', 'rolls', 'bonus_rolls', 'entries', 'conditions', 'functions'), 'pool')
        if not isinstance(pool.get('entries'), list): raise UnsupportedLoot('missing entries')
        converted = {'rolls': loot_number(pool.get('rolls', 1)), 'entries': [loot_entry(e, items, blocks) for e in pool['entries']]}
        if 'bonus_rolls' in pool: converted['bonus_rolls'] = loot_number(pool['bonus_rolls'])
        if 'conditions' in pool:
            condition = loot_conditions(pool['conditions'], blocks)
            if condition is not None: converted['condition'] = condition
        if 'functions' in pool:
            modifiers = [loot_modifier(function, blocks) for function in pool['functions']]
            if modifiers: converted['modifier'] = modifiers[0] if len(modifiers) == 1 else modifiers
        result['pools'].append(converted)
    return result


def preserve_bison_loot(output, items, blocks):
    source = DATA / 'tfc/loot_table/entities/bison.json'
    target = output / 'data/tfc/loot_table/entities/bison.json'
    if not source.is_file() or not target.is_file(): return 0
    original = read(source)
    old = json.loads(json.dumps(original))
    for pool in old.get('pools', []):
        pool['conditions'] = [c for c in pool.get('conditions', []) if c.get('condition') != 'tfc:not_predated']
    if read(target) != old:
        # Another generator or datapack owns a different table; leave it alone.
        return 0
    game = vanilla_resources()
    vanilla = {'minecraft:' + name[len('assets/minecraft/items/'):-5] for name in game if name.startswith('assets/minecraft/items/') and name.endswith('.json')}
    write(target, convert_loot(original, items | vanilla | VANILLA_ITEMS, blocks))
    return 1


def compatible_loot(output, items, blocks):
    game = vanilla_resources()
    vanilla_items = {'minecraft:' + name[len('assets/minecraft/items/'):-5] for name in game if name.startswith('assets/minecraft/items/') and name.endswith('.json')}
    vanilla_blocks = {'minecraft:' + name[len('assets/minecraft/blockstates/'):-5] for name in game if name.startswith('assets/minecraft/blockstates/') and name.endswith('.json')}
    vanilla_entities = {'minecraft:' + name[len('data/minecraft/loot_table/entities/'):-5] for name in game if name.startswith('data/minecraft/loot_table/entities/') and name.endswith('.json')}
    known_items, known_blocks = items | vanilla_items | VANILLA_ITEMS, blocks | vanilla_blocks
    count = 0
    for root in (MAIN, DATA):
        for source in sorted(root.glob('*/loot_table/**/*.json')):
            relative = source.relative_to(root)
            if len(relative.parts) < 4: continue
            namespace, _, category = relative.parts[:3]
            name = namespace + ':' + Path(*relative.parts[3:]).with_suffix('').as_posix()
            target = output / 'data' / relative
            if target.exists(): continue
            if category == 'blocks':
                if name not in known_blocks: continue
                # Evaluate the original explosion filter. The block attaches the contents
                # once, and only if the selected table actually returns this container.
                if name == 'tfc:crucible' or name.startswith(('tfc:ceramic/large_vessel', 'tfc:wood/barrel/')):
                    table = read(source)
                    table['pools'][0]['entries'] = [{'type': 'minecraft:item', 'name': name}]
                    write(target, convert_loot(table, known_items, known_blocks))
                    count += 1
                    continue
            elif category == 'entities':
                if name not in vanilla_entities: continue
            else: continue
            try:
                converted = convert_loot(read(source), known_items, known_blocks)
            except (UnsupportedLoot, KeyError, TypeError, ValueError) as e:
                raise UnsupportedLoot(f'{relative}: {e}') from e
            write(target, converted)
            count += 1
    return count


def tag_label(path, names):
    parts = path.split('/')
    def words(value): return value.replace('_', ' ').title()
    if len(parts) == 4 and parts[:2] == ['definitions', 'deposit']:
        return words(parts[2]) + ' Deposit in ' + words(parts[3])
    if parts[0] == 'recipe_union' and len(parts) == 2:
        return ' or '.join(names) if names else 'Crafting Ingredients'
    return ' / '.join(words(value) for value in parts)


def translate_tags(output):
    langfile = output / 'assets/tfc/lang/en_us.json'
    if not langfile.is_file(): return 0
    lang = read(langfile)
    fallback = {'c:powders/sulfur': 'Sulfur Powders', 'c:tools/spear': 'Spears'}
    changed = 0
    for path in sorted((output / 'data').glob('*/tags/item/**/*.json')):
        relative = path.relative_to(output / 'data')
        namespace, name = relative.parts[0], Path(*relative.parts[3:]).with_suffix('').as_posix()
        if namespace == 'minecraft' or namespace != 'tfc' and namespace + ':' + name not in fallback:
            continue
        key = 'tag.item.' + namespace + '.' + name.replace('/', '.')
        if key in lang: continue
        names = []
        if name.startswith('recipe_union/'):
            for entry in read(path).get('values', []):
                value = entry_id(entry)
                subnamespace, subpath = (value.lstrip('#').split(':', 1) if ':' in value else ('minecraft', value.lstrip('#')))
                prefix = 'tag.item.' if value.startswith('#') else 'item.'
                translated = lang.get(prefix + subnamespace + '.' + subpath.replace('/', '.'))
                names.append(translated or subpath.rsplit('/', 1)[-1].replace('_', ' ').title())
        lang[key] = fallback.get(namespace + ':' + name) or tag_label(name, names)
        changed += 1
    # Fluid ingredients in 26.4 use the same translation convention as item ingredients.
    for path in sorted((output / 'data').glob('*/tags/fluid/**/*.json')):
        relative = path.relative_to(output / 'data')
        namespace, name = relative.parts[0], Path(*relative.parts[3:]).with_suffix('').as_posix()
        if namespace not in ('tfc', 'c'): continue
        key = 'tag.fluid.' + namespace + '.' + name.replace('/', '.')
        if key in lang: continue
        lang[key] = {'plantoil': 'Plant Oil', 'milks': 'Milk', 'dyes': 'Dyes'}.get(name, tag_label(name, []))
        changed += 1

    # Vanilla tags used by viewers without names in the 26.4.1 language files.
    unnamed = {
        'fluid': 'axolotl_tries_to_find dolphin_tries_to_find entity_floatable frog_tries_to_find_land_near swimmable',
        'item': ('brewing_potion_inputs clonable_maps concrete concrete_powders concrete_slabs concrete_stairs cushions '
                 'douses_campfires extendable_maps frostbite_preferred_weapons furnace_fuel_bottom_takeable glazed_terracotta '
                 'jukebox_containers knocks_back_players_even_with_zero_damage mushrooms ores poplar_logs sheep_wool_dyes '
                 'sulfur_cube_food sulfur_cube_swallowable wool_slabs wool_stairs'),
    }
    for kind, paths in unnamed.items():
        for name in paths.split():
            lang.setdefault(f'tag.{kind}.minecraft.' + name, tag_label(name, []))
    for name in ('bouncy', 'cold', 'explosive', 'fast_flat', 'fast_sliding', 'high_resistance', 'hot', 'light',
                 'regular', 'slow_bouncy', 'slow_flat', 'slow_sliding', 'sticky'):
        lang.setdefault('tag.item.minecraft.sulfur_cube_archetype.' + name, tag_label(name, []) + ' Sulfur Cubes')
    if changed: write(langfile, lang)
    return changed


def loom_resources(output, items):
    game = vanilla_resources()
    known = items | {'minecraft:' + name[len('assets/minecraft/items/'):-5] for name in game if name.startswith('assets/minecraft/items/') and name.endswith('.json')}
    count = 0
    for source in sorted((DATA / 'tfc/recipe/loom').glob('*.json')):
        data = read(source)
        if data.get('type') != 'tfc:loom': raise ValueError(f'Unsupported loom recipe type: {source}')
        raw = data.get('ingredient')
        if not isinstance(raw, dict): raise ValueError(f'Unsupported loom ingredient: {source}')
        sized = dict(raw)
        amount = sized.pop('count', 1)
        if type(amount) is not int or not 1 <= amount <= 64: raise ValueError(f'Invalid loom count: {source}')
        if ingredient(sized, output, known) is None or not provider(data.get('result'), known, True):
            print(f'Skipping unregistered loom recipe {source.name}')
            continue
        target = output / 'data' / source.relative_to(DATA)
        if not target.exists():
            write(target, data)
            count += 1
    return count


def pot_resources(output):
    count = 0
    for source in sorted((DATA / 'tfc/recipe/pot').rglob('*.json')):
        data = read(source)
        if data.get('type') not in ('tfc:pot', 'tfc:pot_jam', 'tfc:pot_soup'):
            raise ValueError(f'Unsupported pot recipe type: {source}')
        target = output / 'data' / source.relative_to(DATA)
        if not target.exists():
            write(target, data)
            count += 1
    return count


def barrel_resources(output, items):
    game = vanilla_resources()
    known = items | {'minecraft:' + name[len('assets/minecraft/items/'):-5] for name in game if name.startswith('assets/minecraft/items/') and name.endswith('.json')}
    count = 0
    skipped = []
    for source in sorted((DATA / 'tfc/recipe/barrel').rglob('*.json')):
        data = read(source)
        if data.get('type') not in ('tfc:barrel_instant', 'tfc:barrel_instant_fluid', 'tfc:barrel_sealed'):
            raise ValueError(f'Unsupported barrel recipe type: {source}')
        if any(field in data and not provider(data[field], known, False) for field in ('output_item', 'on_seal', 'on_unseal')):
            skipped.append(source.relative_to(DATA / 'tfc/recipe/barrel').as_posix())
            continue
        target = output / 'data' / source.relative_to(DATA)
        if not target.exists():
            write(target, data)
            count += 1
    if skipped: print(f'Barrel recipes unavailable ({len(skipped)}): ' + ', '.join(skipped))
    return count


def finish(directory, registered_blocks=None, registered_items=None):
    output = Path(directory)
    blocks = manifests('firepit-block', 'vegetation-block', 'stone', 'ore', 'metal-block')
    no_items = manifests('vegetation-no-item')
    items = (blocks - no_items) | manifests('firepit', 'vegetation', 'pottery', 'tool', 'survival', 'metal', 'casting')
    items |= {'tfc:fire_clay', 'tfc:goat_horn', 'tfc:pan/empty', 'tfc:powder/salt', 'tfc:glue', 'tfc:sandpaper'}
    items.update('tfc:gem/' + name for name in ('amethyst', 'diamond', 'emerald', 'lapis_lazuli', 'opal', 'pyrite', 'ruby', 'sapphire', 'topaz'))
    if registered_blocks is not None:
        blocks.update('tfc:' + name for name in registered_blocks)
    if registered_items is not None:
        items.update('tfc:' + name for name in registered_items)
    tags = merge_tags(output, items, blocks)
    recipes = crafting(output, items)
    from vanilla_overrides import recipes as override_vanilla
    override_vanilla(output, items)
    looms = loom_resources(output, items)
    pots = pot_resources(output)
    barrels = barrel_resources(output, items)
    loot = compatible_loot(output, items, blocks) + preserve_bison_loot(output, items, blocks)
    translations = translate_tags(output)
    print(f'{tags} upstream tag sources merged, {recipes} compatible crafting recipes, {looms} live loom recipes, {pots} live pot recipes, {barrels} live barrel recipes, {loot} compatible loot tables, {translations} tag names')
