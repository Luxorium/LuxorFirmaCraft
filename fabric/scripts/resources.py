"""Build the Fabric resources from the upstream source data, without touching the original tree."""

from pathlib import Path
import json
import re
import shutil
from importlib import import_module
import sys

FABRIC = Path(__file__).resolve().parents[1]
SRC = FABRIC.parent / 'src'
MAIN = SRC / 'main/resources'
GENERATED = SRC / 'generated/resources'
ASSETS = MAIN / 'assets/tfc'
MODELS = ASSETS / 'models'


def store(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, separators=(',', ':')), encoding='utf-8')


def copy(src, dst):
    if src.is_dir():
        shutil.copytree(src, dst, dirs_exist_ok=True)
    else:
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(src, dst)


def manifest(name):
    return set((FABRIC / 'build' / (name + '-ids.txt')).read_text().splitlines())


def models_under(pattern):
    return {p.relative_to(MODELS / 'item').with_suffix('').as_posix()
            for p in (MODELS / 'item').glob(pattern)}


def import_assets(target, blocks, items):
    pending = set()
    copied = set()
    textures = set()

    def model(key):
        if key.startswith('tfc:'):
            pending.add(key[4:])
        return {'type': 'minecraft:model', 'model': key}

    for name in sorted(blocks):
        state = Path('blockstates', name + '.json')
        if name == 'plant/pampas_grass':
            spec = json.loads((ASSETS / state).read_text())
            for part in spec['multipart']:
                part['when']['half'] = part['when'].pop('part')
            store(target / state, spec)
        else:
            copy(ASSETS / state, target / state)
        pending.update(re.findall(r'"model"\s*:\s*"tfc:([^"]+)"', (ASSETS / state).read_text()))

    for name in sorted(items):
        ref = 'tfc:item/' + name
        if name == 'obsidian_javelin' or name.startswith(('stone/javelin/', 'metal/javelin/')):
            # The old separate-transforms loader has been replaced by vanilla item definitions.
            spec = model(ref + '_gui')
        elif name == 'ceramic_blowpipe':
            spec = {'type': 'minecraft:select', 'property': 'minecraft:display_context',
                    'cases': [{'when': ['gui', 'ground', 'fixed', 'on_shelf'], 'model': model('tfc:item/blowpipe/ceramic_empty_gui')}],
                    'fallback': model('tfc:item/blowpipe/ceramic_empty_held')}
        elif name == 'handstone':
            spec = {'type': 'minecraft:condition', 'property': 'minecraft:damaged',
                    'on_true': model(ref + '_damaged'), 'on_false': model(ref + '_healthy')}
        else:
            spec = model(ref)
        store(target / 'items' / (name + '.json'), {'model': spec})

    store(target / 'models/item/ceramic/jug_filled.json', {
        'parent': 'minecraft:item/generated', 'textures': {
            'layer0': 'tfc:item/ceramic/jug_empty', 'layer1': 'tfc:item/ceramic/jug_overlay'}})
    jug = model('tfc:item/ceramic/jug_filled')
    jug['tints'] = [{'type': 'minecraft:constant', 'value': tint} for tint in (-1, -12615211)]
    store(target / 'items/ceramic/jug_filled.json', {'model': jug})

    # Guide-only models let the book show upstream icons without registering unfinished items.
    icons = {'grass/' + path.stem for path in (MODELS / 'item/grass').glob('*.json')}
    for folder in ('categories', 'entries'):
        for source in (ASSETS / 'patchouli_books/field_guide/en_us' / folder).rglob('*.json'):
            icon = json.loads(source.read_text()).get('icon', '')
            if isinstance(icon, str) and icon.startswith('tfc:') and not icon.endswith('.png'):
                icons.add(icon[4:].split('[')[0])
    for key in sorted(icons - items):
        if not (MODELS / 'item' / (key + '.json')).exists():
            continue
        spec = model('tfc:item/' + key)
        if key.startswith('grass/'):
            spec['tints'] = [{'type': 'minecraft:constant', 'value': -7817936}]
        store(target / 'items/field_guide' / (key + '.json'), {'model': spec})

    while pending:
        name = pending.pop()
        if name in copied:
            continue
        copied.add(name)
        path = Path('models', name + '.json')
        src = target / path if (target / path).exists() else ASSETS / path
        data = json.loads(src.read_text())
        if data.get('loader') == 'tfc:trim':
            data = {'parent': 'minecraft:item/generated', 'textures': {'layer0': data['textures']['armor']}}
        if data.get('loader') == 'tfc:leaves':
            data = data['dense_leaves']
        if data.get('loader') == 'tfc:plant':
            data = data['blooming']
        if data.get('loader') == 'tfc:fluid_container':
            data = {'parent': 'minecraft:item/generated', 'textures': {'layer0': data['textures']['base']}}
        if name == 'item/grass_inv':
            # In 26.4 a model can only use one atlas. Keep the overlay with its dirt sides.
            for part in ('top', 'overlay'):
                original = data['textures'][part][4:]
                block = 'block/guide/' + original.removeprefix('item/')
                copy(ASSETS / 'textures' / (original + '.png'), target / 'textures' / (block + '.png'))
                data['textures'][part] = 'tfc:' + block
        if name == 'item/bloomery':
            data['textures']['particle'] = '#all'
        if name == 'block/wood/support/oak_inventory':
            data['textures']['particle'] = '#texture'
        if name == 'item/channel':
            data['textures']['particle'] = '#0'
        if 'loader' in data:
            raise ValueError(f'Unconverted model loader in {name}')
        model(data.get('parent', ''))
        textures.update(t[4:] for t in data.get('textures', {}).values() if t.startswith('tfc:'))
        store(target / path, data)

    for name in sorted(textures):
        if name.startswith(('item/wood/twig_', 'item/wood/lumber_', 'item/wood/chest_minecart_cover_', 'item/wood/water_wheel_')):
            continue  # Generated by the items atlas from upstream wood palettes.
        path = Path('textures', name + '.png')
        if not (target / path).exists():
            copy(ASSETS / path, target / path)
        metadata = path.with_suffix('.png.mcmeta')
        if (ASSETS / metadata).is_file():
            copy(ASSETS / metadata, target / metadata)

    print(f'{len(blocks)} shared block states, {len(items)} item definitions, {len(copied)} linked models')


def translate_brand(target):
    # Keep the original Field Guide, keys, placeholders, and all unrelated strings intact.
    keys = ('fml.menu.mods.info.description.tfc', 'generator.tfc.overworld',
            'tfc.commands.disabled_by_tfc', 'tfc.tooltip.create_world.title',
            'tfc.advancements.story.root.title', 'tfc.advancements.world.root.title',
            'tfc.advancements.story.root.description', 'tfc.advancements.world.root.description')
    for path in (ASSETS / 'lang').glob('*.json'):
        lang = json.loads(path.read_text(encoding='utf-8'))
        for key in keys:
            value = re.sub('TerraFirmaCraft|群峦传说|群巒傳說|羣巒傳説', 'LuxorFirmaCraft', lang[key], flags=re.I)
            lang[key] = re.sub('TFC', 'LuxorFirmaCraft' if key.endswith('.title') else 'LFC', value, flags=re.I)
        lang[keys[0]] = 'LuxorFirmaCraft'
        store(target / 'lang' / path.name, lang)


def region_biomes(output):
    from vegetation import biome_features
    # Keep the original generator key and the other two dimensions unchanged.
    preset = json.loads((GENERATED / 'data/tfc/worldgen/world_preset/overworld.json').read_text())
    generator = preset['dimensions']['minecraft:overworld']['generator']
    generator.pop('tfc_settings')
    store(output / 'data/tfc/worldgen/world_preset/overworld.json', preset)
    store(output / 'data/minecraft/tags/worldgen/world_preset/normal.json', {'values': ['tfc:overworld']})

    names = []
    for file in sorted((MAIN / 'data/tfc/worldgen/biome').glob('*.json')):
        old = json.loads(file.read_text())
        biome = {k: old[k] for k in ('has_precipitation', 'temperature', 'downfall')}
        colors = {key: f'#{color:06x}' for key, color in old['effects'].items()}
        biome['effects'] = {'water_color': colors.pop('water_color')}
        attributes = {'minecraft:visual/' + k: v for k, v in colors.items()}
        spawns = {}
        for group, entries in old['spawners'].items():
            for entry in entries:
                if not entry['type'].startswith('minecraft:'):
                    continue
                lo, hi = entry['minCount'], entry['maxCount']
                count = lo if lo == hi else {'type': 'minecraft:uniform', 'min_inclusive': lo, 'max_inclusive': hi}
                spawns.setdefault(group, []).append({'type': entry['type'], 'count': count, 'weight': entry['weight']})
        if spawns:
            attributes['minecraft:gameplay/natural_mob_spawns'] = {
                'modifier': 'overlay', 'argument': {'spawn_costs': {}, 'spawns_by_category': spawns}}
        biome['attributes'] = attributes
        biome['carvers'] = []
        # Underground decoration, after terrain and rock placement. Keep ordinary worlds untouched.
        biome['features'] = biome_features(old)
        store(output / 'data/tfc/worldgen/biome' / file.name, biome)
        names.append('tfc:' + file.stem)
    store(output / 'data/minecraft/tags/worldgen/biome/is_overworld.json', {'values': names})
    print(f'{len(names)} original biomes in the default LuxorFirmaCraft world preset')


def generate(output):
    if output != FABRIC / 'build/generated/resources' or output.is_symlink():
        raise ValueError('Expected the Fabric build resource directory')
    if output.exists():
        shutil.rmtree(output)
    output.mkdir(parents=True)
    for module in ('knapping', 'knapping_tools', 'stone', 'ore', 'pottery', 'survival', 'metal', 'casting', 'data', 'vegetation', 'firepit'):
        import_module(module).generate(output)

    target = output / 'assets/tfc'
    translate_brand(target)
    events = json.loads((target / 'sounds.json').read_text())
    original = json.loads((ASSETS / 'sounds.json').read_text())
    for event in ('dirt_slide_short', 'rock_slide_long', 'rock_slide_long_fake', 'rock_slide_short', 'rock_smash'):
        name = 'random.' + event
        events[name] = original[name]
        for sound in original[name]['sounds']:
            path = Path('sounds', sound[4:] + '.ogg')
            copy(ASSETS / path, target / path)
    store(target / 'sounds.json', events)
    region_biomes(output)
    for folder in ('textures/gui/icons/overlay.png', 'patchouli_books/field_guide', 'textures/gui/book', 'textures/gui/knapping',
                   'textures/gui/knapping.png', 'textures/item/pan', 'textures/mob_effect/thirst.png'):
        copy(ASSETS / folder, target / folder)
    copy(GENERATED / 'assets/tfc/field_guide/config_defaults.json', target / 'field_guide/config_defaults.json')
    # Read-only guide reference data. Only ported recipes enter the live recipe registry.
    copy(GENERATED / 'data/tfc/recipe', target / 'field_guide/recipe')
    copy(MAIN / 'data/tfc/worldgen/configured_feature/vein', output / 'tfc/geology/vein')
    copy(GENERATED / 'data/tfc/tfc/worldgen/rock_settings', output / 'tfc/geology/rock_settings')
    copy(GENERATED / 'data/tfc/worldgen/world_preset/overworld.json', output / 'tfc/geology/overworld.json')

    blocks = manifest('firepit-block') | manifest('vegetation-block') | manifest('stone') | manifest('ore') | manifest('metal-block')
    items = manifest('firepit') | (blocks - manifest('vegetation-no-item')) | manifest('vegetation') | {'fire_clay', 'goat_horn', 'pan/empty', 'powder/salt'}
    for group in ('pottery', 'tool', 'survival', 'metal', 'casting'):
        items.update(manifest(group))
    for pattern in ('stone/*/*.json', 'obsidian_*.json', 'ore/*.json', 'ceramic/unfired_*.json'):
        items.update(name for name in models_under(pattern)
                     if not name.endswith(('_gui', '_in_hand', '_throwing', '_throwing_base')))
    import_assets(target, blocks, items)
    import_module("firepit").finish(output)


if __name__ == '__main__':
    generate(Path(sys.argv[1]).resolve())
