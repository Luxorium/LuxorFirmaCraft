"""Map the 1.21 TFC worldgen files to the equivalent 26.4 registries, keeping their keys."""

import json
from pathlib import Path


def convert(node):
    if isinstance(node, list):
        return [convert(part) for part in node]
    if not isinstance(node, dict):
        return node
    kind = node.get('type')
    if kind == 'minecraft:simple_state_provider':
        return convert(node['state'])
    if kind == 'minecraft:dual_noise_provider':
        node = {**node, 'type': 'minecraft:dual_noise'}
    if kind == 'minecraft:random_offset':
        return {'type': 'minecraft:offset', 'x': convert(node['xz_spread']),
                'y': convert(node['y_spread']), 'z': convert(node['xz_spread'])}
    if 'Name' in node and set(node) <= {'Name', 'Properties'}:
        state = {'id': node['Name']}
        if node.get('Properties'):
            state['properties'] = node['Properties']
        return state
    return {('base_octave' if key == 'firstOctave' else key): convert(value)
            for key, value in node.items() if key != '__comment__'}


def feature(data):
    kind, config = data['type'], data['config']
    if kind == 'minecraft:random_patch':
        # Preserve all six RNG draws per attempt, including zero spreads.
        return {'type': 'tfc:random_patch', **convert(config)}
    if kind.startswith('minecraft:'):
        output = convert({'type': kind, **config})
        if kind == 'minecraft:geode':
            blocks = output['blocks']
            blocks['inner_placements'] = [state['id'] if isinstance(state, dict) and set(state) == {'id'} else state
                                          for state in blocks['inner_placements']]
        return output
    # TFC's own config codecs also read the original state, fluid and weighted-list forms.
    if kind == 'tfc:block_with_fluid':
        return convert(data)
    return {'type': kind, 'config': config}


def carver(data):
    return {'type': data['type'], **data['config']}


def density(data):
    return {'type': 'tfc:cave_graph', 'graph': data}


ENTRIES = {
    'worldgen/configured_feature': ('worldgen/feature', feature),
    'worldgen/placed_feature': ('worldgen/placed_feature', convert),
    'worldgen/configured_carver': ('worldgen/carver', carver),
    'worldgen/density_function': ('worldgen/density_function', density),
    'tags/worldgen/configured_feature': ('tags/worldgen/feature', convert),
    'tags/worldgen/placed_feature': ('tags/worldgen/placed_feature', convert),
    'tags/worldgen/configured_carver': ('tags/worldgen/carver', convert),
}


def translate(source, destination):
    counts = {}
    for name, (target, transform) in ENTRIES.items():
        base = source / name
        for path in sorted(base.rglob('*.json')):
            try:
                data = transform(json.loads(path.read_text(encoding='utf-8')))
            except (KeyError, TypeError, ValueError) as error:
                raise ValueError(f'Cannot convert {path}: {error}') from error
            out = destination / target / path.relative_to(base)
            out.parent.mkdir(parents=True, exist_ok=True)
            out.write_text(json.dumps(data, separators=(',', ':')), encoding='utf-8')
            counts[name] = counts.get(name, 0) + 1
    return counts


def generate(output):
    src = Path(__file__).resolve().parents[2] / 'src'
    for sub in ('main', 'generated'):
        counts = translate(src / sub / 'resources/data/tfc', output / 'data/tfc')
        print(f'World generation from {sub}: {counts}')


def convert_pack(source, destination):
    """Create a separate pack containing just the supported worldgen entries."""
    import tempfile

    source, destination = Path(source).resolve(), Path(destination).resolve()
    data = source / 'data'
    if not data.is_dir():
        raise ValueError('Expected an unpacked data pack containing a data directory')
    if destination.exists() or destination.is_relative_to(source):
        raise ValueError('Choose a new output directory outside the source pack')
    destination.parent.mkdir(parents=True, exist_ok=True)
    total = 0
    with tempfile.TemporaryDirectory(dir=destination.parent) as temp:
        pack = Path(temp) / 'pack'
        for namespace in sorted(data.iterdir()):
            if namespace.is_dir():
                counts = translate(namespace, pack / 'data' / namespace.name)
                total += sum(counts.values())
        if not total:
            raise ValueError('No supported TFC world generation entries found')
        metadata = {'pack': {'description': f'TFC world generation from {source.name}',
                             'min_format': 129, 'max_format': 129}}
        (pack / 'pack.mcmeta').write_text(json.dumps(metadata, indent=2) + '\n', encoding='utf-8')
        pack.rename(destination)
    return total


if __name__ == '__main__':
    import argparse

    parser = argparse.ArgumentParser(description='Convert TFC 1.21.1 features, carvers, density graphs and their tags to a 26.4.1 pack. Other files are omitted.')
    parser.add_argument('source', type=Path, help='unpacked original data pack')
    parser.add_argument('destination', type=Path, help='new directory for the converted worldgen pack')
    args = parser.parse_args()
    try:
        count = convert_pack(args.source, args.destination)
    except (OSError, ValueError) as error:
        parser.error(str(error))
    print(f'Converted {count} world generation entries. Check pack dependencies before creating a new world.')
