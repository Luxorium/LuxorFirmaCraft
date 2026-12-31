"""Original powder keg recipe and client resources."""
import json
import shutil
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2] / 'src'

def put(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, separators=(',', ':')))

def generate(output):
    output = Path(output)
    recipe = json.loads((ROOT / 'generated/resources/data/tfc/recipe/crafting/powderkeg.json').read_text())
    recipe['key'] = {k: ('#' + v['tag'] if 'tag' in v else v['item']) for k, v in recipe['key'].items()}
    put(output / 'data/tfc/recipe/crafting/powderkeg.json', recipe)
    put(output / 'data/tfc/loot_table/blocks/powderkeg.json', {'type':'minecraft:block','pools':[{'rolls':1,'entries':[{'type':'minecraft:item','name':'tfc:powderkeg'}],'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
    for rel in ('textures/gui/powderkeg.png', 'textures/block/powder/gunpowder.png'):
        target = output / 'assets/tfc' / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ROOT / 'main/resources/assets/tfc' / rel, target)
    return {'powderkeg'}, {'powderkeg'}

def finish(output):
    assets = Path(output) / 'assets/tfc'
    put(assets / 'items/powderkeg.json', {'model':{'type':'minecraft:condition','property':'minecraft:has_component','component':'tfc:contents','on_false':{'type':'minecraft:model','model':'tfc:block/powderkeg'},'on_true':{'type':'minecraft:model','model':'tfc:block/powderkeg_sealed'}}})
