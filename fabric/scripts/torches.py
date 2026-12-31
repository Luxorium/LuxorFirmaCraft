"""Adapt the original torch models and state-based loot."""
import json
from pathlib import Path
from stone import loot_node

MAIN = Path(__file__).resolve().parents[2] / 'src/main/resources'


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')


def generate(output):
    output = Path(output)
    blocks = {'torch', 'wall_torch', 'dead_torch', 'dead_wall_torch'}
    items = {'torch', 'dead_torch'}
    dead = loot_node(json.loads((MAIN / 'data/tfc/loot_table/blocks/dead_torch.json').read_text()))
    alive = {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'tfc:torch'}],
              'condition': {'type': 'minecraft:survives_explosion'}}]}
    for name in sorted(blocks):
        table = dict(dead if name.startswith('dead_') else alive)
        table['random_sequence'] = 'tfc:blocks/' + name
        write(output / f'data/tfc/loot_table/blocks/{name}.json', table)
    write(output / 'data/tfc/tags/item/can_be_lit_on_torch.json', {'values': ['#c:rods/wooden']})
    write(output / 'data/tfc/tags/block/lit_by_dropped_torch.json', {'values': [
        '#minecraft:leaves', 'tfc:thatch', {'id': 'tfc:log_pile', 'required': False}, 'tfc:pit_kiln']})
    return blocks, items
