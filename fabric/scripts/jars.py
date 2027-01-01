"""Preserves, container items, food profiles, and original jar models."""
from pathlib import Path
import json
import shutil
from stone import read, write

ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'
DATA = ROOT / 'generated/resources/data/tfc'
FRUITS = ('blackberry','blueberry','bunchberry','cloudberry','cranberry','elderberry','gooseberry','raspberry','snowberry','strawberry','wintergreen_berry','banana','cherry','green_apple','lemon','olive','orange','peach','plum','red_apple','melon_slice','peanut')


def add_tag(output, path, values):
    target = output / 'data/tfc/tags/item' / (path + '.json')
    old = read(target) if target.exists() else {'values': []}
    seen = {v if isinstance(v,str) else v['id'] for v in old['values']}
    old['values'].extend(v for v in values if (v if isinstance(v,str) else v['id']) not in seen)
    write(target, old)


def copy_jar_models(output):
    target = output / 'assets/tfc'
    copied = set()
    def model(key):
        if not key.startswith('tfc:') or key in copied:
            return
        copied.add(key)
        path = key[4:]
        data = read(ASSETS / 'models' / (path + '.json'))
        write(target / 'models' / (path + '.json'), data)
        model(data.get('parent',''))
        for texture in data.get('textures',{}).values():
            if texture.startswith('tfc:'):
                relative = Path('textures') / (texture[4:] + '.png')
                dest = target / relative
                dest.parent.mkdir(parents=True,exist_ok=True)
                shutil.copyfile(ASSETS / relative,dest)
                meta = relative.with_suffix('.png.mcmeta')
                if (ASSETS / meta).is_file(): shutil.copyfile(ASSETS / meta,target / meta)
    for fruit in FRUITS:
        for suffix in ('','_unsealed'):
            path = 'jar/' + fruit + suffix
            model('tfc:block/' + path)
            write(target / 'items/placed' / (path + '.json'), {'model': {'type': 'minecraft:model', 'model': 'tfc:block/' + path}})
    for name,model_name in (('empty_jar','block/jar/empty'),('empty_jar_with_lid','block/jar')):
        model('tfc:' + model_name)
        write(target / 'items/placed' / (name + '.json'), {'model': {'type': 'minecraft:model', 'model': 'tfc:' + model_name}})


def generate(output):
    output=Path(output)
    items={'empty_jar','empty_jar_with_lid','jar_lid'}
    profiles_path=output / 'tfc/survival/food.json'
    if not profiles_path.is_file(): raise ValueError('Run survival.generate before jars.generate')
    profiles=read(profiles_path)
    kinds=(('sealed_preserves',lambda fruit:'jar/'+fruit),('preserves',lambda fruit:'jar/'+fruit+'_unsealed'),('jam',lambda fruit:fruit+'_jam'))
    for kind,make in kinds:
        generic=read(DATA / 'tfc/food' / (kind+'.json'))
        for fruit in FRUITS:
            path=make(fruit)
            items.add(path)
            if fruit=='peanut':
                source = DATA / ('tfc/food/peanut_jam.json' if kind=='jam' else ('tfc/food/jar/peanut.json' if kind=='sealed_preserves' else 'tfc/food/jar/peanut_unsealed.json'))
                profile=read(source)
            else:
                profile=dict(generic)
                profile['ingredient']={'item':'tfc:'+path}
            profiles['tfc:'+path]=profile
        # Upstream removes the peanut entries from these generic-food tags and handles them separately.
        add_tag(output,'foods/'+kind,['tfc:'+make(fruit) for fruit in FRUITS if fruit!='peanut'])
    write(profiles_path,profiles)
    add_tag(output,'foods/empty_jars',['tfc:empty_jar','tfc:empty_jar_with_lid'])
    add_tag(output,'foods/empty_jars_with_lid',['tfc:empty_jar_with_lid'])
    add_tag(output,'usable_in_jam_sandwich', [
        {'id':'#c:foods/cooked_meat','required':False}, {'id':'#c:foods/cooked_fish','required':False},
        {'id':'#c:foods/dairy','required':False}, '#tfc:foods/preserves', '#tfc:foods/jam',
        'tfc:jar/peanut_unsealed','tfc:peanut_jam'])
    for fruit in FRUITS:
        for source,dest in (('jar/'+fruit,'jar/'+fruit+'_unsealed'),('jar/'+fruit+'_unsealed',fruit+'_jam')):
            recipe={'type':'tfc:advanced_shapeless_crafting','category':'misc','ingredients':['tfc:'+source],
                    'primary_ingredient':'tfc:'+source,
                    'tfc_primary_condition':{'index':0,'ingredient':{'type':'tfc:not_rotten'}},
                    'result':{'id':'tfc:'+dest,'count':1},
                    'tfc_conditions':[{'index':0,'ingredient':{'type':'tfc:not_rotten'}}]}
            name = 'jar/'+fruit+'_unsealed' if source=='jar/'+fruit else fruit+'_jam'
            write(output / 'data/tfc/recipe/crafting' / (name+'.json'),recipe)
    write(output / 'data/tfc/recipe/crafting/empty_jar_with_lid.json',{
        'type':'minecraft:crafting_shapeless','category':'misc',
        'ingredients':['tfc:empty_jar','tfc:jar_lid'],'result':{'id':'tfc:empty_jar_with_lid','count':1}})
    copy_jar_models(output)
    return set(),items


def finish(output):
    # recipes.finish merges upstream NeoForge tags, but the Fabric tag format cannot express remove.
    for tag,excluded in (('foods/sealed_preserves','tfc:jar/peanut'),('foods/preserves','tfc:jar/peanut_unsealed'),('foods/jam','tfc:peanut_jam')):
        path=Path(output) / 'data/tfc/tags/item' / (tag+'.json')
        data=read(path)
        data['values']=[v for v in data['values'] if (v if isinstance(v,str) else v['id'])!=excluded]
        write(path,data)
