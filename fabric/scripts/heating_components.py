"""Generate upstream metal mechanical components and rope assets."""
import json
from pathlib import Path
from stone import loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
MAIN = ROOT / 'main/resources'
DATA = ROOT / 'generated/resources/data/tfc'
BLOCKS = {'fireproof_door', 'steel_pipe', 'steel_rope_anchor', 'crankshaft', 'rope', 'hanging_rope'}
ITEMS = {'fireproof_door', 'steel_pipe', 'steel_rope_anchor', 'crankshaft', 'rope', 'brass_mechanisms'}


def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, separators=(',', ':')))


def generate(output):
    output = Path(output)
    for name in BLOCKS:
        source = MAIN / 'data/tfc/loot_table/blocks' / (name + '.json')
        write(output / 'data/tfc/loot_table/blocks' / source.name, loot_node(json.loads(source.read_text())))
    for name in ('fireproof_door', 'steel_rope_anchor', 'crankshaft', 'rope'):
        source = DATA / 'recipe/crafting' / (name + '.json')
        recipe = json.loads(source.read_text())
        recipe['key'] = {k: v['item'] if 'item' in v else '#' + v['tag'] for k, v in recipe['key'].items()}
        write(output / 'data/tfc/recipe/crafting' / source.name, recipe)
    return set(BLOCKS), set(ITEMS)


def finish(output):
    """Use the original base; the wheel and linkage are rendered by the block entity."""
    output = Path(output)
    source = MAIN / 'assets/tfc/blockstates/crankshaft.json'
    state = json.loads(source.read_text())
    write(output / 'assets/tfc/blockstates/crankshaft.json', state)
    wheel = MAIN / 'assets/tfc/models/block/crankshaft_wheel.json'
    write(output / 'assets/tfc/models/block/crankshaft_wheel.json', json.loads(wheel.read_text()))
