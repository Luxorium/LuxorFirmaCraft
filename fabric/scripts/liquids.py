"""Resources for the upstream nonmetal fluids and their filled buckets."""
from pathlib import Path
import json
import shutil

ROOT = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/tfc'
# Colors are the ARGB values in upstream SimpleFluid and vanilla DyeColor.
COLORS = {
    'brine': 0xffdcd3c9, 'curdled_milk': 0xfffffbe8, 'limewater': 0xffb4b4b4,
    'lye': 0xfffeffde, 'milk_vinegar': 0xfffffbe8, 'olive_oil': 0xff6a7537,
    'olive_oil_water': 0xff4a4702, 'canola_oil': 0xffba8507, 'canola_oil_water': 0xff9f6b07,
    'tannin': 0xff63594e, 'tallow': 0xffede9cf, 'vinegar': 0xffc7c2aa,
    'beer': 0xffc39e37, 'cider': 0xffb0ae32, 'rum': 0xff6e0123, 'sake': 0xffb7d9bc,
    'vodka': 0xffdcdcdc, 'whiskey': 0xff583719, 'corn_whiskey': 0xffd9c7b7, 'rye_whiskey': 0xffc77d51,
    'white_dye': 0xfff9fffe, 'orange_dye': 0xfff9801d, 'magenta_dye': 0xffc74ebd,
    'light_blue_dye': 0xff3ab3da, 'yellow_dye': 0xfffed83d, 'lime_dye': 0xff80c71f,
    'pink_dye': 0xfff38baa, 'gray_dye': 0xff474f52, 'light_gray_dye': 0xff9d9d97,
    'cyan_dye': 0xff169c9c, 'purple_dye': 0xff8932b8, 'blue_dye': 0xff3c44aa,
    'brown_dye': 0xff835432, 'green_dye': 0xff5e7c16, 'red_dye': 0xffb02e26,
    'black_dye': 0xff1d1d21, 'spring_water': 0xff3f76e4,
}


def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, separators=(',', ':')), encoding='utf-8')


def generate(output):
    output = Path(output)
    assets = output / 'assets/tfc'
    overlay = assets / 'textures/item/metal/bucket/overlay.png'
    overlay.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ROOT / 'textures/item/metal/bucket/overlay.png', overlay)
    for name in COLORS:
        write(assets / f'models/item/bucket/{name}.json', {
            'parent': 'minecraft:item/generated',
            'textures': {'layer0': 'minecraft:item/bucket', 'layer1': 'tfc:item/metal/bucket/overlay'},
        })
    # Spring water has the same world behavior as the other native water types.
    for name in ('water', 'swimmable', 'supports_lily_pad', 'supports_frogspawn',
                 'axolotl_tries_to_find', 'dolphin_tries_to_find', 'frog_tries_to_find_land_near'):
        path = output / f'data/minecraft/tags/fluid/{name}.json'
        tag = json.loads(path.read_text(encoding='utf-8')) if path.exists() else {'values': []}
        for value in ('tfc:spring_water', 'tfc:flowing_spring_water'):
            if value not in tag['values']:
                tag['values'].append(value)
        write(path, tag)
    return ({'fluid/' + name for name in COLORS}, {'bucket/' + name for name in COLORS})


def finish(output):
    assets = Path(output) / 'assets/tfc'
    for name, color in COLORS.items():
        signed = color if color < 2**31 else color - 2**32
        write(assets / f'items/bucket/{name}.json', {'model': {
            'type': 'minecraft:model', 'model': 'tfc:item/bucket/' + name,
            'tints': [{'type': 'minecraft:constant', 'value': -1}, {'type': 'minecraft:constant', 'value': signed}],
        }})
