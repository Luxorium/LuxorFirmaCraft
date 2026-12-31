"""Native item definitions for the models that needed NeoForge loaders or item property overrides."""
from pathlib import Path
import json
import shutil

ASSETS = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/tfc'
FLAT = ['gui', 'ground', 'fixed', 'on_shelf']
FLUID = [{'type': 'minecraft:constant', 'value': -1}, {'type': 'tfc:bucket_fluid'}]
HEATS = (0, .3, .4, .5, .75, .9)
# Tridents are drawn upside down in the same way.
FLIPPED = {'left_rotation': [0, 0, 0, 1], 'right_rotation': [0, 0, 0, 1], 'scale': [1, -1, -1], 'translation': [0, 0, 0]}


def write(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, separators=(',', ':')), encoding='utf-8')


def model(name):
    return {'type': 'minecraft:model', 'model': name}


def flat_or_held(flat, held):
    return {'type': 'minecraft:select', 'property': 'minecraft:display_context', 'cases': [{'when': FLAT, 'model': flat}], 'fallback': held}


def source(name):
    return json.loads((ASSETS / 'models/item' / (name + '.json')).read_text())


def finish(output):
    target = Path(output) / 'assets/tfc'
    written = []

    def item(name, spec):
        path = target / 'items' / (name + '.json')
        if not path.exists():
            raise ValueError('No item for model: ' + name)
        write(path, {'model': spec})
        written.append(name)

    def texture(name):
        path = target / 'textures' / (name.removeprefix('tfc:') + '.png')
        path.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ASSETS / 'textures' / (name.removeprefix('tfc:') + '.png'), path)

    def copy_model(name):
        """A model with everything it needs, without NeoForge loaders."""
        data = json.loads((ASSETS / 'models' / (name.removeprefix('tfc:') + '.json')).read_text())
        if 'loader' in data:
            raise ValueError('Model needs a loader: ' + name)
        path = target / 'models' / (name.removeprefix('tfc:') + '.json')
        if not path.exists():
            write(path, data)
        for value in data.get('textures', {}).values():
            if value.startswith('tfc:'):
                texture(value)
        if data.get('parent', '').startswith('tfc:'):
            copy_model(data['parent'])
        return model(name)

    for path in sorted((ASSETS / 'models/item').rglob('*.json')):
        name = path.relative_to(ASSETS / 'models/item').as_posix()[:-5]
        data = json.loads(path.read_text())
        sealed = [entry['model'] for entry in data.get('overrides', []) if 'tfc:sealed' in entry['predicate']]
        if name.startswith('ceramic/') and data.get('loader') == 'tfc:fluid_container' and name != 'ceramic/jug':
            textures = data['textures']
            texture(textures['fluid'])
            write(target / 'models/item' / (name + '_filled.json'), {'parent': 'minecraft:item/generated',
                'textures': {'layer0': textures['base'], 'layer1': textures['fluid']}})
            item(name, {'type': 'minecraft:condition', 'property': 'tfc:bucket_filled',
                'on_true': model('tfc:item/' + name + '_filled') | {'tints': FLUID}, 'on_false': model('tfc:item/' + name)})
        elif sealed and name != 'powderkeg':
            spec = model(data['parent'])
            for component in ('tfc:barrel',) if '/barrel/' in name else ('minecraft:container', 'tfc:contents'):
                spec = {'type': 'minecraft:condition', 'property': 'minecraft:has_component', 'component': component,
                    'on_true': copy_model(sealed[0]), 'on_false': spec}
            item(name, spec)
        elif any('tfc:throwing' in entry['predicate'] for entry in data.get('overrides', [])):
            material = 'obsidian' if name == 'obsidian_javelin' else name.rpartition('/')[2] if name.startswith('metal/') else 'stone'

            def held(base):
                copy_model('tfc:item/' + base)
                return {'type': 'minecraft:special', 'base': 'tfc:item/' + base,
                    'model': {'type': 'tfc:javelin', 'texture': f'tfc:textures/entity/projectiles/{material}_javelin.png'}}
            item(name, flat_or_held(copy_model('tfc:item/' + name + '_gui'), {'type': 'minecraft:condition', 'property': 'tfc:throwing',
                'on_true': held(name + '_throwing_base'), 'on_false': held(name + '_in_hand'), 'transformation': FLIPPED}))
    item('blowpipe', flat_or_held(copy_model('tfc:item/blowpipe/empty_gui'), copy_model('tfc:item/blowpipe/empty_held')))
    for name, prefix in (('blowpipe_with_glass', ''), ('ceramic_blowpipe_with_glass', 'ceramic_')):
        models = 'tfc:item/blowpipe/' + prefix

        def by_heat(*names):
            return {'type': 'minecraft:range_dispatch', 'property': 'tfc:heat',
                'entries': [{'threshold': HEATS[i], 'model': copy_model(models + value)} for i, value in enumerate(names)], 'fallback': copy_model(models + names[0])}
        item(name, flat_or_held(by_heat('gui_cold', 'gui_hot'), by_heat(*'012345')))
    for name in ('ceramic/jug_filled', 'silica_glass_bottle_filled', 'hematitic_glass_bottle_filled', 'olivine_glass_bottle_filled', 'volcanic_glass_bottle_filled'):
        item(name, model('tfc:item/' + name) | {'tints': FLUID})
    # The original shows decorated trees at Christmas, which the client turns on by date.
    festive = Path(output) / 'resourcepacks/christmas'
    for path in sorted((ASSETS / 'models/block/plant/krummholz_dynamic').glob('*.json')):
        parent = json.loads(path.read_text())['xmas_tree']['parent']
        copy_model(parent)
        write(festive / 'assets/tfc/models/block/plant/krummholz_dynamic' / path.name, {'parent': parent})
    write(festive / 'pack.mcmeta', {'pack': {'description': 'TerraFirmaCraft Christmas trees', 'min_format': 104, 'max_format': 104}})
    print(len(written), 'item definitions with changing looks')
