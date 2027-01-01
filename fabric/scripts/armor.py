"""Adapt upstream metal armor models and equipment textures to 26.4."""
from pathlib import Path
import json
import shutil
from zipfile import ZipFile
from recipes import vanilla_jar
from stone import read, write

SRC = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/tfc'
METALS = ('copper', 'bismuth_bronze', 'black_bronze', 'bronze', 'wrought_iron',
          'steel', 'black_steel', 'blue_steel', 'red_steel')
SLOTS = {'helmet': 'head', 'chestplate': 'chest', 'greaves': 'leg', 'boots': 'foot'}


def generate(output):
    output = Path(output)
    items = {'metal/' + slot + '/' + metal for metal in METALS for slot in SLOTS}
    items.update('metal/unfinished_' + slot + '/' + metal for metal in METALS for slot in SLOTS)
    items.update('metal/horse_armor/' + metal for metal in METALS)
    write(output / 'data/tfc/tags/item/metal_armor_repair_materials.json', {'values': []})
    for slot, tag in SLOTS.items():
        target = output / f'data/minecraft/tags/item/{tag}_armor.json'
        old = read(target) if target.exists() else {'values': []}
        for metal in METALS:
            item = f'tfc:metal/{slot}/{metal}'
            if item not in old['values']:
                old['values'].append(item)
        write(target, old)
    for metal in METALS:
        layers = {kind: [{'texture': f'tfc:{metal}'}]
                  for kind in ('humanoid', 'humanoid_baby', 'humanoid_leggings', 'horse_body')}
        write(output / f'assets/tfc/equipment/{metal}.json', {'layers': layers})
        for kind, layer in (('humanoid', 1), ('humanoid_baby', 1), ('humanoid_leggings', 2)):
            source = SRC / f'textures/models/armor/{metal}_layer_{layer}.png'
            target = output / f'assets/tfc/textures/entity/equipment/{kind}/{metal}.png'
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, target)
        source = SRC / f'textures/entity/horse/armor/horse_armor_{metal}.png'
        target = output / f'assets/tfc/textures/entity/equipment/horse_body/{metal}.png'
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, target)
    return items


VANILLA_TRIMS = ('quartz', 'iron', 'netherite', 'redstone', 'copper', 'gold', 'emerald', 'diamond', 'lapis', 'amethyst', 'resin')
TFC_TRIMS = ('amethyst', 'diamond', 'emerald', 'lapis_lazuli', 'opal', 'pyrite', 'ruby', 'sapphire', 'topaz',
             'rose_gold', 'gold', 'silver', 'sterling_silver', 'bismuth')


def finish(output):
    """Give every armor piece an icon for each vanilla and TFC trim, and package the TFC trim materials."""
    output = Path(output)
    assets = output / 'assets/tfc'
    for trim in TFC_TRIMS:
        source = read(SRC.parents[1] / f'data/tfc/trim_material/{trim}.json')
        write(output / f'data/tfc/trim_material/{trim}.json', {'palette_id': f'tfc:trim/{trim}', 'description': source['description']})
        target = assets / f'textures/palettes/trim/{trim}.png'
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(SRC / f'textures/color_palettes/trims/{trim}.png', target)
    for slot in SLOTS:
        shutil.copyfile(SRC / f'textures/item/{slot}_trim.png', assets / f'textures/item/{slot}_trim.png')
    atlas = output / 'assets/minecraft/atlases/items.json'
    sources = read(atlas) if atlas.exists() else {'sources': []}
    sources['sources'].append({'type': 'paletted_permutations', 'palette_key': 'minecraft:trim_base',
        'textures': [f'tfc:item/{slot}_trim' for slot in SLOTS],
        'permutations': {**{trim: f'minecraft:trim/{trim}' for trim in VANILLA_TRIMS},
                         **{trim + '_tfc': f'tfc:trim/{trim}' for trim in TFC_TRIMS}}})
    write(atlas, sources)
    trims = [(f'minecraft:trim/{trim}', trim) for trim in VANILLA_TRIMS] + [(f'tfc:trim/{trim}', trim + '_tfc') for trim in TFC_TRIMS]
    for metal in METALS:
        for slot in SLOTS:
            base = f'metal/{slot}/{metal}'
            cases = []
            for material, trim in trims:
                model = f'item/{base}_{trim}_trim'
                write(assets / f'models/{model}.json', {'parent': 'minecraft:item/generated',
                    'textures': {'layer0': f'tfc:item/{base}', 'layer1': f'tfc:item/{slot}_trim_{trim}'}})
                cases.append({'when': material, 'model': {'type': 'minecraft:model', 'model': 'tfc:' + model}})
            write(assets / f'items/{base}.json', {'model': {
                'type': 'minecraft:select', 'property': 'tfc:trim_palette', 'cases': cases,
                'fallback': {'type': 'minecraft:model', 'model': f'tfc:item/{base}'},
            }})
    vanilla_icons(output)


def vanilla_icons(output):
    """TFC also colors trims on the leather and chainmail icons."""
    with ZipFile(vanilla_jar()) as jar:
        for armor in ('leather', 'chainmail'):
            for slot, piece in (('helmet', 'helmet'), ('chestplate', 'chestplate'), ('greaves', 'leggings'), ('boots', 'boots')):
                name = f'{armor}_{piece}'
                item = json.loads(jar.read(f'assets/minecraft/items/{name}.json'))
                plain = item['model']['fallback']
                item['model']['property'] = 'tfc:trim_palette'
                for case in item['model']['cases']:
                    names = case['when'] if isinstance(case['when'], list) else [case['when']]
                    palettes = [json.loads(jar.read(f'data/{namespace}/trim_material/{path}.json'))['palette_id']
                                for namespace, path in (name.split(':', 1) for name in names)]
                    case['when'] = palettes if isinstance(case['when'], list) else palettes[0]
                textures = json.loads(jar.read(f'assets/minecraft/models/item/{name}.json'))['textures']
                for trim in TFC_TRIMS:
                    model = f'item/trimmed/{name}_{trim}'
                    write(output / f'assets/tfc/models/{model}.json', {'parent': 'minecraft:item/generated',
                        'textures': {**textures, f'layer{len(textures)}': f'tfc:item/{slot}_trim_{trim}_tfc'}})
                    item['model']['cases'].append({'when': f'tfc:trim/{trim}', 'model': {**plain, 'model': 'tfc:' + model}})
                write(output / f'assets/minecraft/items/{name}.json', item)
