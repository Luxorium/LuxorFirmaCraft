"""Port the upstream knapped tool assembly recipes and the relevant parts of the tool tags."""

import json
from pathlib import Path
import sys


DATA = Path(__file__).resolve().parents[2] / 'src/generated/resources/data'


def generate(output: Path):
    output = Path(output)

    def write(path, value):
        file = output / 'data' / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(json.dumps(value, indent=2) + '\n', encoding='utf-8')

    crafting = DATA / 'tfc/recipe/crafting'
    tools = set()
    for path in [*sorted(crafting.glob('stone/*/*.json')), *sorted(crafting.glob('obsidian_*.json'))]:
        recipe = json.loads(path.read_text())
        if recipe['key']['S'] != [{'tag': 'c:rods/wooden'}, {'item': 'minecraft:bone'}]:
            raise ValueError(f'Unexpected handle ingredients in {path}')
        recipe['key'] = {'S': '#tfc:stone_tool_handles', 'X': recipe['key']['X']['item']}
        recipe['category'] = 'equipment'
        tools.add(recipe['result']['id'])
        write(path.relative_to(DATA), recipe)
    if len(tools) != 31:
        raise ValueError(f'Expected 31 knapped tool recipes, got {len(tools)}')

    arrow = json.loads((crafting / 'arrow.json').read_text())
    arrow['key'] = {key: '#' + part['tag'] if 'tag' in part else part['item']
                    for key, part in arrow['key'].items()}
    write('tfc/recipe/crafting/arrow.json', arrow)

    write('tfc/tags/item/stone_tool_handles.json', {'values': ['#c:rods/wooden', 'minecraft:bone']})
    # Upstream stone tiers have no repair ingredient.
    write('tfc/tags/item/stone_tool_repair_materials.json', {'values': []})
    path = 'tfc/tags/block/consumes_tool_durability.json'
    plants = json.loads((DATA / path).read_text())['values']
    write(path, {'values': [{'id': plant, 'required': False} for plant in plants]})
    for tool in ('knife', 'hammer', 'hoe'):
        path = f'tfc/tags/block/mineable/{tool}.json'
        write(path, json.loads((DATA / path).read_text()))

    for namespace, tags in {
        'minecraft': ('axes', 'hoes', 'shovels', 'swords'),
        'tfc': ('tools/stone', 'inefficient_logging_axes', 'skeleton_weapons'),
        'c': ('tools/hammer', 'tools/knife', 'tools/melee_weapon', 'tools/ranged_weapon', 'tools/spear'),
    }.items():
        for name in tags:
            path = f'{namespace}/tags/item/{name}.json'
            values = json.loads((DATA / path).read_text())['values']
            write(path, {'values': [item for item in values if isinstance(item, str) and item in tools]})


if __name__ == '__main__':
    generate(Path(sys.argv[1]))
