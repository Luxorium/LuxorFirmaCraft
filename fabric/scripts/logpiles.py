"""Supply the original log-pile models, textures, tags and recovery item model."""
import json
from pathlib import Path
import shutil

MAIN = Path(__file__).resolve().parents[2] / 'src/main/resources'
GENERATED = Path(__file__).resolve().parents[2] / 'src/generated/resources'


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')


def generate(output):
    output = Path(output)
    assets = output / 'assets/tfc'
    for name in ('log_pile', 'burning_log_pile'):
        target = assets / f'blockstates/{name}.json'
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(MAIN / f'assets/tfc/blockstates/{name}.json', target)
    shutil.copytree(MAIN / 'assets/tfc/models/block/log_pile', assets / 'models/block/log_pile', dirs_exist_ok=True)
    for name in ('log_pile_front', 'log_pile_side', 'molten_lit'):
        target = assets / f'textures/block/{name}.png'
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(MAIN / f'assets/tfc/textures/block/{name}.png', target)
    write(assets / 'models/item/log_pile_recovery.json', {'parent': 'tfc:block/log_pile/log_pile_16'})
    write(assets / 'items/log_pile_recovery.json', {'model': {'type': 'minecraft:model', 'model': 'tfc:item/log_pile_recovery'}})
    for name, kind in (('log_pile_logs', 'item'), ('charcoal_pit_insulation', 'block')):
        target = output / f'data/tfc/tags/{kind}/{name}.json'
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(GENERATED / f'data/tfc/tags/{kind}/{name}.json', target)
    return set(), set()
