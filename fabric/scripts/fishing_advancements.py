"""Convert original fishing and javelin entity-action advancements."""
from pathlib import Path
import json

SOURCE = Path(__file__).resolve().parents[2] / 'src/main/resources/data/tfc/advancement/world'


def finish(output, items):
    output = Path(output)
    for name in ('fishing', 'advanced_fishing', 'greatest_hunter'):
        path = SOURCE / (name + '.json')
        data = json.loads(path.read_text(encoding='utf-8'))
        if name == 'greatest_hunter' and 'spawn_egg/rabbit' not in items:
            continue
        parent = data.get('parent', '')
        if not parent.startswith('tfc:') or not (output / 'data/tfc/advancement' / (parent[4:] + '.json')).is_file():
            continue
        if data['display']['icon']['id'].removeprefix('tfc:') not in items:
            continue
        criterion = data['criteria']['special_condition']
        expected = 'tfc:stab_entity' if name == 'greatest_hunter' else 'tfc:hooked_entity'
        entity = criterion['conditions']['entity']
        if criterion['trigger'] != expected or set(entity) - {'type', 'distance'} or 'type' not in entity:
            raise ValueError('Unsupported entity advancement: ' + str(path))
        if entity['type'].startswith('#tfc:') and not (output / 'data/tfc/tags/entity_type' / (entity['type'][5:] + '.json')).is_file():
            continue
        converted = {'minecraft:entity_type': entity['type']}
        if 'distance' in entity: converted['minecraft:distance'] = entity['distance']
        criterion['conditions']['entity'] = converted
        data.pop('__comment__', None)
        data['display'].pop('background', None)
        target = output / 'data/tfc/advancement/world' / (name + '.json')
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(json.dumps(data,indent=2,ensure_ascii=False)+'\n',encoding='utf-8')
