"""Generate original blast furnace assets, recipes and loot."""
import json
from pathlib import Path
import shutil
from stone import loot_node

MAIN = Path(__file__).resolve().parents[2] / 'src/main/resources'
GENERATED = Path(__file__).resolve().parents[2] / 'src/generated/resources'


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + '\n', encoding='utf-8')


def generate(output):
    output = Path(output)
    assets = output / 'assets/tfc'
    for rel in ('blockstates/blast_furnace.json', 'models/item/blast_furnace.json', 'textures/gui/blast_furnace.png'):
        dst = assets / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(MAIN / 'assets/tfc' / rel, dst)
    for rel in ('models/block/blast_furnace', 'textures/block/devices/blast_furnace'):
        shutil.copytree(MAIN / 'assets/tfc' / rel, assets / rel, dirs_exist_ok=True)
    write(assets / 'items/blast_furnace.json', {'model': {'type': 'minecraft:model', 'model': 'tfc:item/blast_furnace'}})
    loot = json.loads((MAIN / 'data/tfc/loot_table/blocks/blast_furnace.json').read_text())
    write(output / 'data/tfc/loot_table/blocks/blast_furnace.json', loot_node(loot))
    recipe = json.loads((GENERATED / 'data/tfc/recipe/crafting/blast_furnace.json').read_text())
    recipe['key'] = {key: ('#' + value['tag'] if 'tag' in value else value['item']) for key, value in recipe['key'].items()}
    write(output / 'data/tfc/recipe/crafting/blast_furnace.json', recipe)
    for source in (GENERATED / 'data/tfc/recipe/blast_furnace').glob('*.json'):
        dst = output / 'data/tfc/recipe/blast_furnace' / source.name
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, dst)
    return set(), set()
