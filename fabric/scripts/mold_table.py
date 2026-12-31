"""Native casting-channel and pattern-generated mold table assets."""
from pathlib import Path
import json
import shutil
ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'
DATA = ROOT / 'generated/resources/data/tfc'

def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, separators=(',', ':')), encoding='utf-8')

def generate(output):
    output = Path(output)
    target = output / 'assets/tfc'
    base = json.loads((ASSETS / 'models/block/mold_table_base.json').read_text())
    base.pop('loader', None)
    write(target / 'models/block/mold_table_base.json', base)
    channel = json.loads((ASSETS / 'models/block/channel_connection.json').read_text())
    channel['textures']['particle'] = '#0'
    write(target / 'models/block/channel_connection.json', channel)
    for source in sorted((ASSETS / 'models/block/mold/ceramic').glob('*.json')):
        model = json.loads(source.read_text())
        pattern = model.pop('pattern')
        model.pop('loader', None)
        faces = {d: {'texture': '#0'} for d in ('up','down','north','south','east','west')}
        model['elements'] = [{'from': [r + 1, 1, c + 1], 'to': [r + 2, 2, c + 2], 'faces': faces}
                             for r, row in enumerate(pattern) for c, value in enumerate(row) if value != ' ']
        relative = 'ceramic/' + source.stem
        write(target / f'models/block/mold/{relative}.json', model)
        write(target / f'items/placed_mold/{relative}.json', {'model': {'type': 'minecraft:model', 'model': 'tfc:block/mold/' + relative}})
    for texture in ('block/mold', 'block/molten_still'):
        src = ASSETS / ('textures/' + texture + '.png')
        if src.exists():
            dst = target / ('textures/' + texture + '.png'); dst.parent.mkdir(parents=True, exist_ok=True); shutil.copyfile(src, dst)
    source = DATA / 'tags/item/usable_in_mold_table.json'
    write(output / 'data/tfc/tags/item/usable_in_mold_table.json', json.loads(source.read_text()))
    return {'channel', 'mold_table'}, {'channel', 'mold_table'}
