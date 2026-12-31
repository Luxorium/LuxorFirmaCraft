"""Import crop species, states, assets and harvest tables from the upstream source."""
import json
import re
from pathlib import Path
from stone import loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
MAIN = ROOT / 'main/resources'
GENERATED = ROOT / 'generated/resources/data'


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2) + '\n', encoding='utf-8')


def generate(output):
    output = Path(output)
    text = (ROOT / 'main/java/net/dries007/tfc/common/blocks/crop/Crop.java').read_text()
    pattern = re.compile(r'^\s{4}([A-Z_]+)\((-?[\d.]+)f,\s*(-?[\d.]+)f,\s*(-?[\d.]+)f,\s*(\d+)([^\n]*)', re.M)
    specs = []
    tall = {'green_bean', 'maize', 'tomato', 'jute', 'papyrus', 'sugarcane'}
    sticks = {'green_bean', 'tomato'}
    spreads = {'pumpkin', 'melon'}
    pickable = {'tomato', 'red_bell_pepper', 'yellow_bell_pepper'}
    for name, n, p, k, first, rest in pattern.findall(text):
        name = name.lower(); first = int(first)
        match = re.match(r',\s*(\d+),\s*(true|false)', rest)
        maximum = first + int(match.group(1)) - 1 if name in tall and match else first - 1
        specs.append(dict(name=name, n=float(n), p=float(p), k=float(k), max_age=maximum,
                          single_max=first - 1, tall=name in tall, stick=name in sticks,
                          flooded=name == 'rice', spreading=name in spreads, pickable=name in pickable))
    assert len(specs) == 29 and len({s['name'] for s in specs}) == 29
    write(output / 'tfc/crops/species.json', specs)
    names = [s['name'] for s in specs]
    blocks = {f'{kind}/{name}' for kind in ('crop', 'dead_crop', 'wild_crop') for name in names}
    items = {f'{kind}/{name}' for kind in ('seeds', 'wild_crop') for name in names}
    for name in sorted(blocks):
        source = MAIN / 'data/tfc/loot_table/blocks' / (name + '.json')
        table = loot_node(json.loads(source.read_text()))
        table['random_sequence'] = 'tfc:blocks/' + name
        write(output / 'data/tfc/loot_table/blocks' / (name + '.json'), table)
    available = {'tfc:' + name for name in blocks}
    for namespace in ('minecraft', 'tfc', 'c'):
        folder = GENERATED / namespace / 'tags/block'
        if not folder.exists(): continue
        for source in sorted(folder.rglob('*.json')):
            values = [v for v in json.loads(source.read_text())['values'] if isinstance(v, str) and v in available]
            if not values: continue
            target = output / 'data' / source.relative_to(GENERATED)
            existing = json.loads(target.read_text()) if target.exists() else {'values': []}
            existing['values'].extend(v for v in values if v not in existing['values'])
            write(target, existing)
    return blocks, items
