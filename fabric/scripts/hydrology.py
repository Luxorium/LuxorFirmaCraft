"""Export TFC flood-fill lakes and source spring configurations for 26.4."""
import json
from pathlib import Path

WORLD = Path(__file__).resolve().parents[2] / 'src/main/resources/data/tfc/worldgen'
LAKES = ('flood_fill_lake', 'tuya_caldera', 'volcano_caldera', 'fuji_caldera', 'fuji_spring',
         'tahoma_caldera', 'tahoma_spring', 'kelimutu_lava', 'kelimutu_spring_water', 'kelimutu_water',
         'wizard_island_lava', 'wizard_island_spring', 'underground_flood_fill_lake')
SPRINGS = ('extra_water_surface_spring', 'glacial_spring', 'ice_sheet_spring', 'lava_spring',
           'lava_surface_spring', 'water_spring', 'water_surface_spring', 'glacial_oceanic_spring')
STRATOVOLCANO_RIVULETS = ('fuji_rivulet', 'tahoma_rivulet', 'crater_lake_rivulet', 'crater_lake_sulfur')
RIVULETS = ('ocean_ridge_rivulet', 'tuya_rivulet', 'volcano_rivulet', *STRATOVOLCANO_RIVULETS)


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')), encoding='utf-8')


def fluid_state(state):
    # The 1.21 source water/lava states encode `falling`, but source fluids
    # still create a level-0 source block. 26.4 represents source/level instead.
    name = state['Name']
    if name not in ('minecraft:water', 'minecraft:lava'):
        raise ValueError(f'Unsupported legacy spring fluid: {name}')
    return {'id': name, 'properties': {'source': 'true', 'level': '8'}}


def generate(output):
    data = Path(output) / 'data/tfc/worldgen'
    for name in (*LAKES, *SPRINGS, *RIVULETS):
        placed = json.loads((WORLD / 'placed_feature' / (name + '.json')).read_text())
        configured = json.loads((WORLD / 'configured_feature' / (placed['feature'].removeprefix('tfc:') + '.json')).read_text())
        expected = 'tfc:flood_fill_lake' if name in LAKES else 'tfc:spring' if name in SPRINGS else 'tfc:rivulet'
        if configured['type'] != expected:
            raise ValueError(f'Unexpected feature type for {name}')
        config = dict(configured['config'])
        config['type'] = 'tfc:hydro_lake' if name in LAKES else 'tfc:hydro_spring' if name in SPRINGS else 'tfc:hydro_rivulet'
        if name in SPRINGS:
            config['state'] = fluid_state(config['state'])
        modifiers = []
        for modifier in placed['placement']:
            if modifier['type'] == 'tfc:climate':
                if 'climate' in config:
                    raise ValueError(f'Multiple climate filters for {name}')
                config['climate'] = {k: v for k, v in modifier.items() if k != 'type'}
            elif modifier['type'] == 'tfc:stratovolcano' and name in LAKES and modifier.get('center') is True:
                modifiers.append({'type': 'tfc:stratovolcano_center', **{k: v for k, v in modifier.items() if k not in ('type', 'center')}})
            elif modifier['type'] == 'tfc:stratovolcano' and name in STRATOVOLCANO_RIVULETS and not modifier.get('center'):
                modifiers.append({'type': 'tfc:volcanic_easing', 'kind': 'stratovolcano', **{k: v for k, v in modifier.items() if k != 'type'}})
            elif modifier['type'] in ('tfc:volcano', 'tfc:tuya', 'tfc:ocean_ridge'):
                if name in LAKES and modifier.get('center') is True:
                    modifiers.append({'type': 'tfc:volcanic_center', 'kind': modifier['type'].removeprefix('tfc:')})
                    continue
                if name not in RIVULETS or modifier.get('center', False) or 'placement_filter' in config:
                    raise ValueError(f'Unsupported centered feature filter for {name}')
                config['placement_filter'] = {'kind': modifier['type'].removeprefix('tfc:'),
                                              **{k: v for k, v in modifier.items() if k not in ('type', 'center')}}
            else:
                modifiers.append(modifier)
        if name in RIVULETS and name not in STRATOVOLCANO_RIVULETS and 'placement_filter' not in config:
            raise ValueError(f'Missing source filter for {name}')
        path = 'hydrology_pass/' + name
        write(data / 'feature' / (path + '.json'), config)
        write(data / 'placed_feature' / (path + '.json'), {'feature': 'tfc:' + path, 'placement': modifiers})
