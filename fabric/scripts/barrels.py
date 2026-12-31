"""Expose upstream wood barrel assets and reloadable treatment definitions."""
from pathlib import Path
import json
import shutil
from stone import loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'
DATA = ROOT / 'generated/resources/data/tfc'


def generate(output):
    output = Path(output)
    woods = sorted(p.stem for p in (ASSETS / 'blockstates/wood/barrel').glob('*.json'))
    blocks = {f'wood/barrel/{wood}' for wood in woods} | {'barrel_rack'}
    for wood in woods:
        source = DATA / 'recipe/crafting/wood/barrel' / (wood + '.json')
        recipe = json.loads(source.read_text())
        recipe['key'] = {key: value['item'] if 'item' in value else '#' + value['tag']
                         for key, value in recipe['key'].items()}
        target = output / 'data/tfc/recipe/crafting/wood/barrel' / source.name
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(json.dumps(recipe, separators=(',', ':')))
    rack = json.loads((DATA / 'recipe/crafting/barrel_rack.json').read_text())
    rack['key'] = {key: value['item'] if 'item' in value else '#' + value['tag'] for key, value in rack['key'].items()}
    target = output / 'data/tfc/recipe/crafting/barrel_rack.json'
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(rack, separators=(',', ':')))
    source_loot = ROOT / 'main/resources/data/tfc/loot_table/blocks/barrel_rack.json'
    loot = loot_node(json.loads(source_loot.read_text()))
    target = output / 'data/tfc/loot_table/blocks/barrel_rack.json'
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(loot, separators=(',', ':')))
    src = DATA / 'recipe/barrel'
    dst = output / 'data/tfc/tfc/barrel_recipe'
    shutil.copytree(src, dst, dirs_exist_ok=True)
    return blocks, set(blocks)


def finish(output):
    source = ASSETS / 'textures/gui/barrel.png'
    target = Path(output) / 'assets/tfc/textures/gui/barrel.png'
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, target)
