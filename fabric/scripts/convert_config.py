"""Convert TFC 1.21.1 settings to Fabric properties in a new directory (Python 3.11+)."""

import argparse
import json
from pathlib import Path
import re
import tomllib


# In the original server config, these pairs share a single stored value.
SPLIT = {
    'general.fireStarterChance': 'general.flintAndPyriteChance',
    'items.molds.moldIngotCapacity': 'items.molds.moldFireIngotCapacity',
    'items.molds.moldScytheBladeCapacity': 'items.molds.moldBellCapacity',
}


def settings(section, prefix=''):
    for name, value in section.items():
        if not re.fullmatch(r'[A-Za-z0-9_-]+', name):
            raise ValueError(f'Unsupported section or key {name!r}')
        key = prefix + name
        if isinstance(value, dict):
            yield from settings(value, key + '.')
        elif isinstance(value, (str, bool, int, float)) or isinstance(value, list) and all(isinstance(v, str) for v in value):
            yield key, value
        else:
            raise ValueError(f'Unsupported value for {key}')


def encode(value):
    text = value if isinstance(value, str) else json.dumps(value, ensure_ascii=False, allow_nan=False)
    return text.replace('\\', '\\\\').replace('\n', '\\n').replace('\r', '\\r').replace('\t', '\\t')


def convert(source, destination):
    outputs = {}
    for kind in ('server', 'common', 'client'):
        path = source / f'tfc-{kind}.toml'
        if not path.is_file():
            continue
        with path.open('rb') as file:
            entries = dict(settings(tomllib.load(file)))
        if kind == 'server':
            for old, new in SPLIT.items():
                if old in entries:
                    entries.setdefault(new, entries[old])
        outputs[f'tfc-{kind}.properties'] = ''.join(f'{key}={encode(value)}\n' for key, value in entries.items())
    if not outputs:
        raise ValueError('Expected tfc-server.toml, tfc-common.toml or tfc-client.toml')
    destination.mkdir(parents=True, exist_ok=False)
    for name, data in outputs.items():
        (destination / name).write_text(data, encoding='utf-8')
        print(f'{name} — {len(data.splitlines())} settings')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path, help='Directory containing original TOML files')
    parser.add_argument('destination', type=Path, help='New output directory')
    args = parser.parse_args()
    try:
        convert(args.source, args.destination)
    except (OSError, ValueError) as error:
        parser.error(str(error))
