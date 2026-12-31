"""Build metal registration data, alloy and heating values, storage recipes, tags and loot."""

from pathlib import Path
import sys

from stone import DATA, UPSTREAM, loot_node, read, write

FABRIC = Path(__file__).resolve().parents[1]
MAIN = UPSTREAM / 'main/resources'
RECIPES = DATA / 'tfc/recipe'
FORMS = ('ingot', 'double_ingot', 'rod', 'sheet', 'double_sheet')
STAGES = ('block', 'exposed_block', 'weathered_block', 'oxidized_block')


def generate(output):
    models = MAIN / 'assets/tfc/models/item'
    forms = {path.relative_to(models).with_suffix('').as_posix()
             for kind in FORMS for path in (models / 'metal' / kind).glob('*.json')}
    blocks = {path.relative_to(models).with_suffix('').as_posix()
              for kind in STAGES for path in (models / 'metal' / kind).glob('*.json')}
    assert len(forms) == 28 + 4 * 19 and len(blocks) == (19 + 3 * 7) * 3
    build = FABRIC / 'build'
    build.mkdir(exist_ok=True)
    for name, ids in [('metal', forms), ('metal-block', blocks)]:
        (build / (name + '-ids.txt')).write_text(''.join(i + '\n' for i in sorted(ids)))

    heat = {}
    for path in sorted((DATA / 'tfc/tfc/fluid_heat').glob('*.json')):
        data = read(path)
        assert data['fluid'] == 'tfc:metal/' + path.stem and 'metal/ingot/' + path.stem in forms
        heat[path.stem] = {'temperature': data['melt_temperature'], 'specificHeat': data['specific_heat_capacity']}

    alloys = []
    for path in sorted((RECIPES / 'alloy').glob('*.json')):
        data = read(path)
        write(output / 'data' / path.relative_to(DATA), data)
        ingredients = {entry['fluid'].removeprefix('tfc:metal/'): {'min': entry['min'], 'max': entry['max']}
                       for entry in data['contents']}
        assert ingredients.keys() <= heat.keys() and data['result'] == 'tfc:metal/' + path.stem and path.stem in heat
        alloys.append({'result': path.stem, 'ingredients': ingredients})

    # Keep heating outputs separate from the starting metal. Wrought iron melts into cast iron.
    melts = {}
    durability = []
    for part in ('ore', 'metal'):
        for path in sorted((RECIPES / 'heating' / part).rglob('*.json')):
            data = read(path)
            name = path.relative_to(RECIPES / 'heating').with_suffix('').as_posix()
            ingredient = data['ingredient']
            if 'tag' in ingredient:
                assert 'tfc:' + name in read(DATA / 'c/tags/item' / (ingredient['tag'][2:] + '.json'))['values']
            else:
                assert ingredient['item'] == 'tfc:' + name
            fluid = data['result_fluid']
            metal = fluid['id'].removeprefix('tfc:metal/')
            assert metal in heat
            melts[name] = {'metal': metal, 'amount': fluid['amount'], 'temperature': data['temperature']}
            if data.get('use_durability'):
                durability.append(name)
    assert forms | blocks <= melts.keys()
    items = {}
    for path in sorted((DATA / 'tfc/tfc/item_heat').rglob('*.json')):
        data = read(path)
        ingredient = data['ingredient']
        for entry in ingredient if isinstance(ingredient, list) else [ingredient]:
            if 'tag' in entry:
                namespace, tag = entry['tag'].split(':')
                values = read(DATA / namespace / 'tags/item' / (tag + '.json'))['values']
            else:
                values = [entry['item']]
            for value in values:
                if isinstance(value, str) and value.startswith('tfc:') and value[4:] in melts:
                    items[value[4:]] = {'capacity': data['heat_capacity'],
                                        'forgingTemperature': data['forging_temperature'],
                                        'weldingTemperature': data['welding_temperature']}
    assert items.keys() == melts.keys()
    write(output / 'tfc/metals.json', {'heat': heat, 'alloys': alloys, 'melts': melts,
                                       'durability': durability, 'items': items})

    for name in sorted(blocks):
        table = Path('data/tfc/loot_table/blocks/' + name + '.json')
        loot = loot_node(read(MAIN / table))
        loot['random_sequence'] = 'tfc:blocks/' + name
        write(output / table, loot)

    for path in sorted((RECIPES / 'crafting/metal/block').glob('*.json')):
        recipe = read(path)
        if recipe['type'] == 'tfc:advanced_shaped_crafting':
            column = recipe.pop('input_column')
            remainder = recipe.pop('remainder')
            assert column == 2 and recipe['key']['H']['tag'] == 'c:tools/hammer'
            assert remainder['modifiers'] == [{'type': 'tfc:damage_crafting_remainder'}]
            recipe['type'] = 'tfc:metal_plating'
            recipe['category'] = 'building'
        recipe['key'] = {slot: '#' + entry['tag'] for slot, entry in recipe['key'].items()}
        write(output / 'data' / path.relative_to(DATA), recipe)

    for group in ('item', 'block'):
        allowed = {'tfc:' + name for name in (blocks | forms if group == 'item' else blocks)}
        for namespace in ('minecraft', 'tfc', 'c'):
            for src in sorted((DATA / namespace / 'tags' / group).rglob('*.json')):
                matches = [v for v in read(src)['values'] if isinstance(v, str) and v in allowed]
                if not matches:
                    continue
                dst = output / 'data' / src.relative_to(DATA)
                previous = read(dst) if dst.exists() else {'values': []}
                previous['values'].extend(v for v in matches if v not in previous['values'])
                write(dst, previous)

    for name in ('ingots', 'double_ingots', 'sheets', 'double_sheets', 'rods'):
        path = Path('c/tags/item/' + name + '.json')
        target = output / 'data' / path
        previous = read(target) if target.exists() else {'values': []}
        for tag in read(DATA / path)['values']:
            if tag not in previous['values'] and (target.parent / (tag[3:] + '.json')).is_file():
                previous['values'].append(tag)
        write(target, previous)


if __name__ == '__main__':
    generate(Path(sys.argv[1]))
