"""Original bear textures, egg assets, loot and powder-snow immunity."""
import json
import shutil
from pathlib import Path
from stone import loot_node

ROOT=Path(__file__).resolve().parents[2]
ASSETS=ROOT/'src/main/resources/assets/tfc'
DATA=ROOT/'src/generated/resources/data/tfc'
NAMES=('polar_bear','grizzly_bear','black_bear','cougar','panther','lion','sabertooth','tiger',
       'wolf','hyena','direwolf','crocodile','rat','lemming','mongoose','jerboa','turtle','pond_turtle','leopard_seal','fox','panda','ocelot','frog','armadillo','rabbit')
VANILLA={'fox','panda','ocelot','frog','armadillo','rabbit'}
TEXTURES=tuple('seal' if n=='leopard_seal' else n for n in NAMES if n not in VANILLA)+('rat_young',)

def write(path,value):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(value,indent=2,ensure_ascii=False)+'\n',encoding='utf8')

def generate(output):
    output=Path(output)
    for name in TEXTURES:
        source=ASSETS/f'textures/entity/animal/{name}.png'
        dest=output/f'assets/tfc/textures/entity/animal/{name}.png'
        dest.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(source,dest)
    write(output/'data/tfc/tags/block/bear_immune_blocks.json',{'values':['minecraft:powder_snow']})
    return set(),{f'spawn_egg/{name}' for name in NAMES}

def predation(node):
    # Share the exact predator rule every other animal table is converted with.
    if isinstance(node,list): return [predation(child) for child in node]
    if not isinstance(node,dict): return node
    if node=={"type":"tfc:not_predated"}:
        import recipes
        return recipes.loot_condition({"condition":"tfc:not_predated"},set())
    return {key:predation(child) for key,child in node.items()}

def finish(output):
    output=Path(output)
    for name in NAMES:
        loot=predation(loot_node(json.loads((DATA/f'loot_table/entities/{name}.json').read_text(encoding='utf8'))))
        write(output/f'data/tfc/loot_table/entities/{name}.json',loot)
