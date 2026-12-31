"""Expose the original hide and jute-net item IDs to the asset and recipe passes."""
from pathlib import Path

SOURCE = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/tfc/models/item'
ITEMS = {size + '_' + stage + '_hide'
         for size in ('small', 'medium', 'large')
         for stage in ('raw', 'soaked', 'scraped', 'prepared', 'sheepskin')}
ITEMS |= {'treated_hide', 'jute_net', 'dirty_jute_net'}


def generate(output):
    for name in sorted(ITEMS):
        if not (SOURCE / (name + '.json')).is_file():
            raise FileNotFoundError('Missing upstream model for ' + name)
    return set(ITEMS)
