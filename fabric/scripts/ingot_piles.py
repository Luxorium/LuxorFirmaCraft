"""Block assets and source metal textures for ordered ingot piles."""
import json
import shutil
from pathlib import Path
SOURCE = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/tfc'

def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')), encoding='utf-8')

def generate(output):
    assets = Path(output) / 'assets/tfc'
    for block in ('ingot_pile', 'double_ingot_pile'):
        write(assets / 'blockstates' / (block + '.json'), {'variants': {'': {'model': 'tfc:block/' + block}}})
        write(assets / 'models/block' / (block + '.json'), {'textures': {'particle': 'tfc:block/metal/smooth/unknown'}, 'elements': []})
        write(assets / 'models/item' / (block + '_recovery.json'), {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'tfc:item/metal/ingot/copper'}})
    for texture in (SOURCE / 'textures/block/metal/smooth').glob('*.png'):
        target = assets / 'textures/block/metal/smooth' / texture.name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(texture, target)
    return {'ingot_pile', 'double_ingot_pile'}, {'ingot_pile_recovery', 'double_ingot_pile_recovery'}
