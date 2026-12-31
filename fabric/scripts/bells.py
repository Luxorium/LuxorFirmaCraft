"""Original TFC bells, light and coke powder resources."""
import json
import shutil
from pathlib import Path
from stone import loot_node

ROOT=Path(__file__).resolve().parents[2]
MAIN=ROOT/'src/main/resources'
GENERATED=ROOT/'src/generated/resources'

def write(path,value):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(value,separators=(',',':')),encoding='utf-8')

def generate(directory):
    output=Path(directory)
    blocks={'brass_bell','bronze_bell','light'}
    items=set(blocks)|{'powder/coke'}
    for name in ('brass_bell','bronze_bell'):
        path=Path('data/tfc/loot_table/blocks')/(name+'.json')
        table=loot_node(json.loads((MAIN/path).read_text(encoding='utf-8')))
        table['random_sequence']='tfc:blocks/'+name
        write(output/path,table)
    recipe=json.loads((GENERATED/'data/tfc/recipe/crafting/black_dye.json').read_text(encoding='utf-8'))
    recipe['ingredients']=[[part['item'] if 'item' in part else '#'+part['tag'] for part in alternatives] for alternatives in recipe['ingredients']]
    write(output/'data/tfc/recipe/crafting/black_dye.json',recipe)
    for source in (MAIN,GENERATED):
        for namespace in ('minecraft','tfc','c'):
            for kind in ('block','item'):
                base=source/'data'/namespace/'tags'/kind
                if not base.exists(): continue
                allowed={'tfc:'+name for name in (blocks if kind=='block' else items)}
                for path in base.rglob('*.json'):
                    data=json.loads(path.read_text(encoding='utf-8'))
                    values=[v for v in data.get('values',[]) if isinstance(v,str) and v in allowed]
                    if not values: continue
                    target=output/path.relative_to(source)
                    previous=json.loads(target.read_text(encoding='utf-8')) if target.exists() else {'values':[]}
                    previous['values'].extend(v for v in values if v not in previous['values'])
                    write(target,previous)
    for material in ('brass','bronze'):
        source=MAIN/'assets/tfc/textures/entity/bell'/(material+'.png')
        target=output/'assets/tfc/textures/entity/bell'/source.name
        target.parent.mkdir(parents=True,exist_ok=True); shutil.copyfile(source,target)
    return blocks,items

def finish(directory):
    output=Path(directory)
    # The original item/light parent no longer exists in 26.4. Retain the
    # vanilla level-sensitive item artwork using its current select model.
    cases=[{'when':str(level),'model':{'type':'minecraft:model','model':f'minecraft:item/light_{level:02d}'}} for level in range(16)]
    write(output/'assets/tfc/items/light.json',{'model':{'type':'minecraft:select','property':'minecraft:block_state','block_state_property':'level','cases':cases,'fallback':{'type':'minecraft:model','model':'minecraft:item/light_15'}}})
    (output/'assets/tfc/models/item/light.json').unlink(missing_ok=True)
    atlas=output/'assets/minecraft/atlases/blocks.json'
    data=json.loads(atlas.read_text(encoding='utf-8')) if atlas.exists() else {'sources':[]}
    for material in ('brass','bronze'):
        entry={'type':'minecraft:single','resource':'tfc:entity/bell/'+material}
        if entry not in data['sources']: data['sources'].append(entry)
    write(atlas,data)
