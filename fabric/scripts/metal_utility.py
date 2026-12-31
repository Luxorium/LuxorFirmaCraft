"""Additional upstream metal utility tools and their 26.4 item models."""
from pathlib import Path
import shutil

from armor import METALS
from stone import read, write

ASSETS = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/tfc'
KINDS = ('fish_hook', 'fishing_rod', 'shears', 'shield', 'tuyere')


def generate(output):
    # The common asset and recipe passes import these IDs after this call.
    return {f'metal/{kind}/{metal}' for metal in METALS for kind in KINDS}


def finish(output):
    assets = Path(output) / 'assets/tfc'
    for metal in METALS:
        for kind, suffix, prop in (('fishing_rod', 'cast', 'minecraft:fishing_rod/cast'),
                                   ('shield', 'blocking', 'minecraft:using_item')):
            base = f'item/metal/{kind}/{metal}'
            special = base + '_' + suffix
            model = read(ASSETS / f'models/{special}.json')
            if model.get('parent', '').startswith('item/'):
                model['parent'] = 'minecraft:' + model['parent']
            model.pop('overrides', None)
            if kind == 'shield':
                # The upstream model predates mandatory particle sprites.
                model['textures'].setdefault('particle', next(v for v in model['textures'].values() if not v.startswith('#')))
                ordinary = assets / f'models/{base}.json'
                ordinary_model = read(ordinary)
                ordinary_model['textures'].setdefault('particle', next(v for v in ordinary_model['textures'].values() if not v.startswith('#')))
                write(ordinary, ordinary_model)
            # These models are introduced after the common asset traversal.
            for texture in model.get('textures', {}).values():
                if texture.startswith('tfc:'):
                    relative = Path('textures', texture[4:] + '.png')
                    target = assets / relative
                    target.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copyfile(ASSETS / relative, target)
            write(assets / f'models/{special}.json', model)
            write(assets / f'items/metal/{kind}/{metal}.json', {'model': {
                'type': 'minecraft:condition', 'property': prop,
                'on_false': {'type': 'minecraft:model', 'model': 'tfc:' + base},
                'on_true': {'type': 'minecraft:model', 'model': 'tfc:' + special},
            }})
