"""Package upstream loot and models for registered aquatic plants."""
import json
from pathlib import Path

from stone import loot_node

MAIN = Path(__file__).resolve().parents[2] / 'src/main/resources'
NAMES = ('arrowhead', 'bur_reed', 'cattail', 'marigold', 'pickerelweed', 'lotus',
         'duckweed', 'green_algae', 'white_water_lily', 'purple_water_lily', 'yellow_water_lily',
         'sago', 'milfoil', 'sargassum', 'mussels', 'barnacles',
         'anemone_green', 'anemone_purple', 'anemone_large_orange', 'anemone_large_purple', 'starfish',
         'manatee_grass', 'star_grass', 'turtle_grass', 'coontail', 'eel_grass', 'gutweed', 'laminaria',
         'badderlocks', 'cordgrass', 'sea_lavender', 'phragmite', 'water_taro', 'pistia', 'red_algae')


def generate(output):
    output = Path(output)
    blocks = {'plant/' + name for name in NAMES} | {'sea_pickle'}
    items = set(blocks)
    for species in ('tube', 'brain', 'bubble', 'fire', 'horn'):
        for life in ('coral', 'dead_coral'):
            base = 'coral/' + species + '_' + life
            blocks.update((base, base + '_fan', base + '_wall_fan'))
            items.update((base, base + '_fan'))
    for name in sorted(blocks):
        path = Path('data/tfc/loot_table/blocks') / (name + '.json')
        source = json.loads((MAIN / path).read_text(encoding='utf-8'))
        table = loot_node(source)
        table['random_sequence'] = 'tfc:blocks/' + name
        destination = output / path
        destination.parent.mkdir(parents=True, exist_ok=True)
        destination.write_text(json.dumps(table, indent=2) + '\n', encoding='utf-8')
    return blocks, items
