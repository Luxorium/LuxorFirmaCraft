"""Import TFC mount loot, saddlebag textures and spawn-egg assets."""
import json
import shutil
from pathlib import Path
import recipes
ROOT=Path(__file__).resolve().parents[2]/'src'
ASSETS=ROOT/'main/resources/assets/tfc'
DATA=ROOT/'generated/resources/data/tfc'
NAMES=('donkey','mule','horse','dromedary_camel','bactrian_camel')

def write(path,value):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(value,separators=(',',':')))

def generate(output):
    output=Path(output)
    # 26.4 validates the equipped stack against the mount's entity type even after loading.
    tags = output / 'data/minecraft/tags/entity_type'
    write(tags / 'can_equip_saddle.json', {'values': [f'tfc:{name}' for name in NAMES]})
    write(tags / 'can_wear_horse_armor.json', {'values': ['tfc:horse']})
    for source in (ASSETS/'textures/entity/chest/horse').glob('*.png'):
        target=output/'assets/tfc/textures/entity/chest/horse'/source.name
        target.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(source,target)
    for name in ('bactrian_camel_young','bactrian_camel_old','bactrian_camel_saddle','bactrian_camel_old_saddle'):
        source=ASSETS/f'textures/entity/animal/{name}.png'
        target=output/f'assets/tfc/textures/entity/animal/{name}.png'
        target.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(source,target)
    for name in NAMES:
        original=json.loads((DATA/f'loot_table/entities/{name}.json').read_text())
        pools=[]
        for pool in original['pools']:
            entries=[]
            for old in pool['entries']:
                entry={'type':old['type'],'name':old['name']}
                functions=old.get('functions',[])
                if functions:
                    assert len(functions)==1 and functions[0]['function']=='minecraft:set_count'
                    entry['modifier']={'type':'minecraft:set_count','count':functions[0]['count']}
                entries.append(entry)
            new={'rolls':pool.get('rolls',1),'entries':entries}
            if pool.get('conditions'):new['condition']=recipes.loot_conditions(pool['conditions'],set())
            pools.append(new)
        write(output/f'data/tfc/loot_table/entities/{name}.json',{'type':'minecraft:entity','random_sequence':f'tfc:entities/{name}','pools':pools})
    return {f'spawn_egg/{name}' for name in NAMES}
