"""Translate upstream default 1.21 carvers into the 26.4 carver registry."""
from pathlib import Path
import json

MAIN = Path(__file__).resolve().parents[2] / 'src/main/resources'


def generate(output):
    destination = Path(output) / 'data/tfc/worldgen/carver'
    destination.mkdir(parents=True, exist_ok=True)
    for source in sorted((MAIN / 'data/tfc/worldgen/configured_carver').glob('*.json')):
        original = json.loads(source.read_text(encoding='utf-8'))
        kind, config = original['type'], original['config']
        if kind == 'tfc:cave':
            result = {
                'type': 'minecraft:cave', 'probability': config['probability'], 'y': config['y'],
                'count': {'type': 'minecraft:very_biased_to_bottom', 'min_inclusive': 0, 'max_inclusive': 14},
                'thickness': {'type': 'minecraft:trapezoid', 'min': 0.0, 'max': 3.0, 'plateau': 1.0},
                'weird_thickness_bias': True, 'room_vertical_radius_multiplier': config['yScale'],
                'horizontal_radius_multiplier': config['horizontal_radius_multiplier'],
                'vertical_radius_multiplier': config['vertical_radius_multiplier'],
                'floor_level': config['floor_level'],
            }
        elif kind == 'tfc:canyon':
            result = {'type': 'minecraft:canyon', 'probability': config['probability'], 'y': config['y'],
                      'vertical_rotation': config['vertical_rotation'],
                      'shape': {**config['shape'], 'y_scale': config['yScale']}}
        else:
            raise ValueError(f'Unsupported upstream carver {kind} in {source}')
        (destination / source.name).write_text(json.dumps(result, separators=(',', ':')), encoding='utf-8')
    return set(), set()
