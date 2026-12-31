"""Install upstream javelin entity textures and resolve its vanilla sound samples."""
from pathlib import Path
import json
import shutil

SOURCE=Path(__file__).resolve().parents[2] / 'src/main/resources/assets/tfc'
MATERIALS=('stone','obsidian','copper','bronze','bismuth_bronze','black_bronze','wrought_iron','steel','black_steel','blue_steel','red_steel')


def finish(output):
    target=Path(output) / 'assets/tfc'
    for name in MATERIALS:
        path=Path('textures/entity/projectiles') / (name+'_javelin.png')
        (target/path).parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(SOURCE/path,target/path)
    sounds=target/'sounds.json'
    definitions=json.loads(sounds.read_text(encoding='utf-8'))
    source=json.loads((SOURCE/'sounds.json').read_text(encoding='utf-8'))
    for name in ('item.javelin.throw','item.javelin.hit_ground','item.javelin.hit'):
        entry=source[name]
        for index,sample in enumerate(entry['sounds']):
            if isinstance(sample,str) and sample.startswith('item/trident/'):
                entry['sounds'][index]='minecraft:'+sample
            elif isinstance(sample,dict) and sample.get('name','').startswith('item/trident/'):
                sample['name']='minecraft:'+sample['name']
        definitions[name]=entry
    sounds.write_text(json.dumps(definitions,separators=(',',':')),encoding='utf-8')
