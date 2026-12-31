"""Restore upstream peat and thatch-bed loot, tags, fuel and item tint."""
import json
from pathlib import Path
from stone import loot_node

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / 'src/main/resources'
GENERATED = ROOT / 'src/generated/resources'


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')), encoding='utf-8')


def generate(directory):
    output = Path(directory)
    blocks = {'peat', 'peat_grass', 'thatch_bed'}
    items = set(blocks)
    for name in ('peat', 'peat_grass'):
        path = Path('data/tfc/loot_table/blocks') / (name + '.json')
        table = loot_node(json.loads((MAIN / path).read_text(encoding='utf-8')))
        table['random_sequence'] = 'tfc:blocks/' + name
        write(output / path, table)
    fuel = Path('data/tfc/tfc/fuel/peat.json')
    fuel_data = json.loads((GENERATED / fuel).read_text(encoding='utf-8'))
    ingredient = fuel_data['ingredient']
    if isinstance(ingredient, dict):
        fuel_data['ingredient'] = ingredient['item'] if 'item' in ingredient else '#' + ingredient['tag']
    write(output / fuel, fuel_data)
    for source in (MAIN, GENERATED):
        for namespace in ('minecraft', 'tfc', 'c'):
            for kind in ('block', 'item'):
                base = source / 'data' / namespace / 'tags' / kind
                if not base.exists(): continue
                allowed = {'tfc:' + name for name in (blocks if kind == 'block' else items)}
                for path in base.rglob('*.json'):
                    data = json.loads(path.read_text(encoding='utf-8'))
                    values = [v for v in data.get('values', []) if isinstance(v, str) and v in allowed]
                    if not values: continue
                    destination = output / path.relative_to(source)
                    previous = json.loads(destination.read_text(encoding='utf-8')) if destination.exists() else {'values': []}
                    previous['values'].extend(v for v in values if v not in previous['values'])
                    write(destination, previous)
    for kind, name, value in (('block','thatch_bed_thatch','tfc:thatch'), ('item','thatch_bed_hides','tfc:large_raw_hide')):
        dest=output / 'data/tfc/tags' / kind / (name + '.json')
        old=json.loads(dest.read_text(encoding='utf-8')) if dest.exists() else {'values': []}
        if value not in old['values']: old['values'].append(value)
        write(dest,old)
    return blocks, items


def finish(directory):
    item=Path(directory) / 'assets/tfc/items/peat_grass.json'
    spec=json.loads(item.read_text(encoding='utf-8'))
    spec['model']['tints']=[{'type':'minecraft:constant','value':-7817936}]
    write(item,spec)
