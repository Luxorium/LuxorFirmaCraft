"""Hydrothermal vent and the source-scheduled ocean-ridge patch."""
import json
from pathlib import Path

WORLD = Path(__file__).resolve().parents[2] / 'src/main/resources/data/tfc/worldgen'


def store(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')), encoding='utf-8')


def triangle(spread):
    return {'type': 'minecraft:trapezoid', 'min': -spread, 'max': spread, 'plateau': 0}


def generate(output):
    output = Path(output)
    patch = json.loads((WORLD / 'configured_feature/hydrothermal_vent_patch.json').read_text())['config']
    source = json.loads((WORLD / 'placed_feature/hydrothermal_vent_patch.json').read_text())['placement']
    placement = []
    for modifier in source:
        if modifier['type'] == 'tfc:ocean_ridge':
            placement.append({'type': 'tfc:hydrothermal_ocean_ridge',
                              **{k: v for k, v in modifier.items() if k != 'type'}})
        else:
            placement.append(modifier)
    placement.extend([
        {'type': 'minecraft:count', 'count': patch['tries']},
        {'type': 'minecraft:offset', 'x': triangle(patch['xz_spread']),
         'y': triangle(patch['y_spread']), 'z': triangle(patch['xz_spread'])},
        {'type': 'minecraft:heightmap', 'heightmap': 'OCEAN_FLOOR_WG'}])
    path = 'hydrothermal_pass/vent_patch'
    store(output / ('data/tfc/worldgen/feature/' + path + '.json'),
          {'type': 'tfc:geology_groundcover', 'block': 'tfc:hydrothermal_vent'})
    store(output / ('data/tfc/worldgen/placed_feature/' + path + '.json'),
          {'feature': 'tfc:' + path, 'placement': placement})
    generate_springs(output)
    generate_fissures(output)
    return {'hydrothermal_vent', 'freshwater_bubble_column', 'saltwater_bubble_column',
            'spring_water_bubble_column'}, {'hydrothermal_vent'}

# Export all upstream weighted spring selector entries as real child placed features.
# The duplicate entries in the vanilla selector list are intentional weights.
SPRING_FEATURES = ('sapphire_empty_hot_spring', 'emerald_empty_hot_spring', 'empty_hot_spring',
                   'sapphire_hot_spring', 'emerald_hot_spring', 'hot_spring', 'lava_hot_spring')
SPRING_SELECTORS = ('random_active_hot_spring', 'random_empty_hot_spring')


def generate_springs(output):
    data = Path(output) / 'data/tfc/worldgen'
    for name in SPRING_FEATURES:
        configured = json.loads((WORLD / 'configured_feature' / (name + '.json')).read_text())
        placed = json.loads((WORLD / 'placed_feature' / (name + '.json')).read_text())
        if configured['type'] != 'tfc:hot_spring':
            raise ValueError(f'Unexpected hot spring: {name}')
        config = {'kind': 'hot_spring', 'config': configured['config']}
        modifiers = []
        for modifier in placed['placement']:
            if modifier['type'] == 'tfc:climate':
                if 'climate' in config:
                    raise ValueError(f'Multiple climate modifiers: {name}')
                config['climate'] = {k: v for k, v in modifier.items() if k != 'type'}
            else:
                modifiers.append(modifier)
        path = 'hydrothermal_pass/' + name
        store(data / ('feature/' + path + '.json'), {'type': 'tfc:hydrothermal_spring', 'spring': config})
        store(data / ('placed_feature/' + path + '.json'), {'feature': 'tfc:' + path, 'placement': modifiers})
    for name in SPRING_SELECTORS:
        configured = json.loads((WORLD / 'configured_feature' / (name + '.json')).read_text())
        placed = json.loads((WORLD / 'placed_feature' / (name + '.json')).read_text())
        if configured['type'] != 'minecraft:simple_random_selector':
            raise ValueError(f'Unexpected spring selector: {name}')
        children = configured['config']['features']
        if any(not child.startswith('tfc:') or child[4:] not in SPRING_FEATURES for child in children):
            raise ValueError(f'Unsupported spring child: {name}')
        path = 'hydrothermal_pass/' + name
        store(data / ('feature/' + path + '.json'), {'type': 'minecraft:simple_random_selector',
              'features': ['tfc:hydrothermal_pass/' + child[4:] for child in children]})
        store(data / ('placed_feature/' + path + '.json'), {'feature': 'tfc:' + path, 'placement': placed['placement']})


def generate_fissures(output):
    data = Path(output) / 'data/tfc/worldgen'
    configs = {}
    for file in (WORLD / 'configured_feature').glob('*fissure.json'):
        entry = json.loads(file.read_text())
        configs[file.stem] = entry
        path = 'hydrothermal_pass/' + file.stem
        if entry['type'] == 'tfc:fissure':
            translated = {'type': 'tfc:hydrothermal_spring',
                          'spring': {'kind': 'fissure', 'config': entry['config']}}
        elif entry['type'] == 'minecraft:simple_random_selector':
            translated = {'type': entry['type'], 'features': [
                'tfc:hydrothermal_pass/' + name.removeprefix('tfc:')
                for name in entry['config']['features']]}
        else:
            raise ValueError(f'Unsupported fissure: {file.name} {entry["type"]}')
        store(data / ('feature/' + path + '.json'), translated)
    for file in (WORLD / 'placed_feature').glob('*fissure.json'):
        placed = json.loads(file.read_text())
        configured = placed['feature'].removeprefix('tfc:')
        if configured not in configs:
            raise ValueError(f'Unknown fissure feature {configured}')
        modifiers = []
        for modifier in placed['placement']:
            if modifier['type'] in ('tfc:volcano', 'tfc:tuya'):
                if not modifier.get('center'):
                    raise ValueError(f'Non-centered fissure placement: {file.name}')
                modifiers.append({'type': 'tfc:volcanic_center', 'kind': modifier['type'].removeprefix('tfc:')})
            elif modifier['type'] == 'tfc:stratovolcano':
                if not modifier.get('center'):
                    raise ValueError(f'Non-centered fissure placement: {file.name}')
                modifiers.append({'type': 'tfc:stratovolcano_center',
                                  **{k: v for k, v in modifier.items() if k not in ('type', 'center')}})
            else:
                modifiers.append(modifier)
        path = 'hydrothermal_pass/' + file.stem
        store(data / ('placed_feature/' + path + '.json'),
              {'feature': 'tfc:hydrothermal_pass/' + configured, 'placement': modifiers})
