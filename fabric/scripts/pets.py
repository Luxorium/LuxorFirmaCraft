"""Import upstream cat and dog diet tags and loot tables."""
import json
import shutil
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
DATA=ROOT/'src/generated/resources/data/tfc'
NAMES=('cat','dog')

def write(path,value):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(value,indent=2,ensure_ascii=False)+'\n',encoding='utf8')

def generate(output):
    output=Path(output)
    for name in NAMES:
        src=DATA/f'tags/item/{name}_food.json'; dest=output/f'data/tfc/tags/item/{name}_food.json'
        dest.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(src,dest)
    return set(),{f'spawn_egg/{name}' for name in NAMES}

def finish(output):
    output=Path(output)
    for name in NAMES:
        source=json.loads((DATA/f'loot_table/entities/{name}.json').read_text(encoding='utf8'))
        pools=[]
        for pool in source['pools']:
            old=pool['entries'][0];entry={'type':'minecraft:item','name':old['name']}
            if old.get('functions'):
                entry['modifier']={'type':'minecraft:set_count','count':old['functions'][0]['count']}
            pools.append({'rolls':pool.get('rolls',1),'entries':[entry]})
        write(output/f'data/tfc/loot_table/entities/{name}.json',{'type':'minecraft:entity','random_sequence':f'tfc:entities/{name}','pools':pools})
