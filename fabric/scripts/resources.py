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
    from groundcover import BLOCK_ALIASES
    pending = set()
    copied = set()
    textures = set()

    def model(key):
        if key.startswith('tfc:'):
            pending.add(key[4:])
        return {'type': 'minecraft:model', 'model': key}

    for name in sorted(blocks):
        state = Path('blockstates', name + '.json')
        copy(ASSETS / state, target / state)
        pending.update(re.findall(r'"model"\s*:\s*"tfc:([^"]+)"', (ASSETS / state).read_text()))

    plant_tints = import_module('plant_seasons').item_tints(items)
    for name in sorted(items):
        ref = 'tfc:item/' + name
        if name == 'obsidian_javelin' or name.startswith(('stone/javelin/', 'metal/javelin/')):
            # The old separate-transforms loader has been replaced by vanilla item definitions.
            spec = model(ref + '_gui')
        elif name == 'ceramic_blowpipe':
            spec = {'type': 'minecraft:select', 'property': 'minecraft:display_context',
                    'cases': [{'when': ['none', 'gui', 'ground', 'fixed', 'on_shelf'], 'model': model('tfc:item/blowpipe/ceramic_empty_gui')}],
                    'fallback': model('tfc:item/blowpipe/ceramic_empty_held')}
        elif name == 'handstone':
            spec = {'type': 'minecraft:condition', 'property': 'tfc:handstone_damaged',
                    'on_true': model(ref + '_damaged'), 'on_false': model(ref + '_healthy')}
        else:
            spec = model(ref)
            if name == 'kaolin_clay_grass' or name.startswith(('grass/', 'clay_grass/')):
                spec['tints'] = [{'type': 'minecraft:constant', 'value': -7817936}]
            elif name in plant_tints or name.startswith('wild_crop/'):
                kind = plant_tints.get(name, 'grass')
                spec['tints'] = [{'type': 'tfc:plant', 'kind': kind}] * (2 if kind == 'grass' else 1)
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
    icons.update({'rock/anvil/gabbro', 'bloomery', 'blast_furnace', 'bellows', 'crucible', 'reinforced_fire_bricks',
                  'wood/axle/oak', 'channel', 'mold_table', 'quern', 'crankshaft', 'wood/water_wheel/oak', 'wood/clutch/oak'})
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
        if data.get('parent') in ('block/template_farmland', 'minecraft:block/template_farmland'):
            data['parent'] = 'minecraft:block/template_cube_bottom_top_indented'
            dirt = data['textures'].pop('dirt')
            data['textures'].update(side=dirt, bottom=dirt)
        if data.get('loader') == 'tfc:trim':
            data = {'parent': 'minecraft:item/generated', 'textures': {'layer0': data['textures']['armor']}}
        if data.get('loader') == 'tfc:leaves':
            for part in ('dense_leaves', 'sparse_leaves', 'bare', 'blooming'):
                model(data[part]['parent'])
            data = data['dense_leaves']
        if data.get('loader') == 'tfc:plant':
            data = import_module('plant_seasons').expand_model(name, data, target, pending, store)
        if data.get('loader') == 'tfc:fluid_container':
            data = {'parent': 'minecraft:item/generated', 'textures': {'layer0': data['textures']['base']}}
        if name == 'item/grass_inv':
            # In 26.4 a model can only use one atlas. Keep the overlay with its dirt sides.
            for part in ('top', 'overlay'):
                original = data['textures'][part][4:]
                block = 'block/guide/' + original.removeprefix('item/')
                copy(ASSETS / 'textures' / (original + '.png'), target / 'textures' / (block + '.png'))
                data['textures'][part] = 'tfc:' + block
        if name.startswith(('block/groundcover/driftwood_', 'block/plant/artists_conk_', 'block/plant/starfish')):
            # Some faces in the exported meshes lack a material. Keep the source UVs
            # and resolve those faces against the matching source sprite.
            for element in data['elements']:
                for side, face in element['faces'].items():
                    if face.get('texture') == '#missing':
                        face['texture'] = '#driftwood' if 'driftwood' in data['textures'] else ('#1' if side == 'up' and '1' in data['textures'] else '#0')
        if name == 'item/bloomery':
            data['textures']['particle'] = '#all'
        if name.startswith('block/wood/support/') and name.endswith('_inventory'):
            data['textures']['particle'] = '#texture'
        if name == 'block/wood/log_fence/inventory':
            data['textures']['particle'] = '#log'
        if name in BLOCK_ALIASES:
            data['textures']['0'] = data['textures']['particle'] = BLOCK_ALIASES[name]
        if name == 'item/channel':
            data['textures']['particle'] = '#0'
        if 'loader' in data:
            raise ValueError(f'Unconverted model loader in {name}')
        model(data.get('parent', ''))
        textures.update(t[4:] for t in data.get('textures', {}).values() if t.startswith('tfc:'))
        store(target / path, data)

    # The block atlas sources provide groundcover aliases without copying the sprite files.
    for name in sorted(textures.difference(alias[4:] for alias in BLOCK_ALIASES.values())):
        if name.startswith(('item/wood/twig_', 'item/wood/lumber_', 'item/wood/chest_minecart_cover_', 'item/wood/water_wheel_')):
            continue  # Generated by the items atlas from upstream wood palettes.
        path = Path('textures', name + '.png')
        if not (target / path).exists():
            copy(ASSETS / path, target / path)
        metadata = path.with_suffix('.png.mcmeta')
        if (ASSETS / metadata).is_file():
            copy(ASSETS / metadata, target / metadata)

    print(f'{len(blocks)} shared block states, {len(items)} item definitions, {len(copied)} linked models')


HOWLS = {'de_de': 'Wolf heult', 'es_es': 'Lobo aúlla', 'ja_jp': 'オオカミが遠吠えする', 'ko_kr': '늑대가 울부짖음', 'pl_pl': 'Wilk wyje',
         'pt_br': 'Lobo uiva', 'ru_ru': 'Волк воет', 'tr_tr': 'Kurt uluyor', 'uk_ua': 'Вовк виє', 'zh_cn': '狼：嚎叫', 'zh_hk': '狼：嚎叫', 'zh_tw': '狼：嚎叫'}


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
        lang['subtitles.entity.tfc.tfc_wolf.howl'] = HOWLS.get(path.stem, 'Wolf howls')
        prompts = FABRIC / 'lang' / path.name
        if prompts.is_file():
            additions = json.loads(prompts.read_text(encoding='utf-8'))
            conflicts = lang.keys() & additions.keys()
            if conflicts:
                raise ValueError(f'{path.name} shadows existing translations: {sorted(conflicts)}')
            lang.update(additions)
        store(target / 'lang' / path.name, lang)


def region_biomes(output, items):
    spawnable = {'tfc:' + name.removeprefix('spawn_egg/') for name in items if name.startswith('spawn_egg/')}
    # Keep the original generator key and the other two dimensions unchanged.
    preset = json.loads((GENERATED / 'data/tfc/worldgen/world_preset/overworld.json').read_text())
    copy(GENERATED / 'data/tfc/tfc/worldgen/rock_settings', output / 'data/tfc/tfc/worldgen/rock_settings')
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
                if not entry['type'].startswith('minecraft:') and entry['type'] not in spawnable:
                    continue
                lo, hi = entry['minCount'], entry['maxCount']
                count = lo if lo == hi else {'type': 'minecraft:uniform', 'min_inclusive': lo, 'max_inclusive': hi}
                spawns.setdefault(group, []).append({'type': entry['type'], 'count': count, 'weight': entry['weight']})
        if spawns:
            attributes['minecraft:gameplay/natural_mob_spawns'] = {
                'modifier': 'overlay', 'argument': {'spawn_costs': {}, 'spawns_by_category': spawns}}
        biome['attributes'] = attributes
        biome['carvers'] = old.get('carvers', {}).get('air', [])
        # Underground decoration, after terrain and rock placement. Keep ordinary worlds untouched.
        biome['features'] = old['features']
        store(output / 'data/tfc/worldgen/biome' / file.name, biome)
        names.append('tfc:' + file.stem)
    # As on 1.21, leave TFC biomes out of the vanilla stronghold and other Overworld structure tags.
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
    import_module("plant_seasons").generate(output)
    equine_items = import_module('donkey').generate(output)
    loot_path = Path('data/tfc/loot_table/entities/bison.json')
    loot = json.loads((GENERATED / loot_path).read_text())
    for pool in loot['pools']:
        # Predation is not yet present on Fabric.
        pool['conditions'] = [c for c in pool.get('conditions', []) if c['condition'] != 'tfc:not_predated']
    store(output / loot_path, loot)
    copy(ASSETS / 'textures/entity/animal/bison.png', target / 'textures/entity/animal/bison.png')
    for folder in ('textures/gui/icons/overlay.png', 'textures/gui/icons.png', 'textures/gui/jei', 'textures/gui/player_calendar.png',
                   'textures/gui/player_nutrition.png', 'textures/gui/player_climate.png', 'patchouli_books/field_guide', 'textures/gui/book', 'textures/gui/knapping',
                   'textures/gui/knapping.png', 'textures/item/pan', 'textures/mob_effect/thirst.png',
                   'textures/misc/ink_splatter.png', 'textures/misc/glow_ink_splatter.png',
                   'textures/mob_effect/ink.png', 'textures/mob_effect/glow_ink.png', 'textures/mob_effect/overburdened.png'):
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
    for module in ('soils', 'aquatic', 'berries', 'groundcover', 'rivers', 'wood_chests', 'wood_signs', 'wood_vehicles', 'nest', 'poultry', 'composter', 'peat_thatch', 'ingot_piles', 'bells', 'lobster_trap', 'buoy', 'predators', 'leftovers', 'hydrothermal', 'tfc_buckets', 'herd', 'pets', 'wild_prey', 'powderkeg', 'wood_storage', 'wood_sluice', 'basket', 'sewing', 'logpiles', 'mold_table', 'firebox', 'blast_furnace', 'crops', 'torches', 'barrels', 'metal_structures', 'glass_bottles', 'glass', 'liquids', 'anvil', 'pottery_metal', 'loom', 'seaice', 'forge', 'jars', 'crucible', 'heating_components', 'climate_instruments', 'mechanical', 'chisel_materials', 'jug_sounds'):
        new_blocks, new_items = import_module(module).generate(output)
        blocks.update(new_blocks)
        items.update(new_items)
    blocks.update({'placed_item', 'ceramic/large_vessel'})
    blocks.update(models_under('ceramic/large_vessel/*.json'))
    items.update({'spawn_egg/bison', 'large_raw_hide'})
    items.update({'blank_disc', 'blubber', 'pure_nitrogen', 'pure_phosphorus', 'pure_potassium', 'soot'})
    items.update(import_module('fishes').items())
    items.update(import_module('armor').generate(output))
    items.update(import_module('hide_items').generate(output))
    items.update(import_module('flower_cutting').generate(output))
    items.update(import_module('metal_utility').generate(output))
    import_module("stone").finish(output, blocks, items)
    items.update(equine_items)
    items.update(import_module('salad').generate(output))
    region_biomes(output, items)
    import_assets(target, blocks, items - {"bucket/salt_water"})
    import_module("peat_thatch").finish(output)
    import_module("tfc_buckets").finish(output)
    blocks.add("scraping")
    import_module("scraping").generate(output, items)
    import_module("powderkeg").finish(output)
    import_module("composter").finish(output)
    import_module("wood_chests").finish(output)
    import_module("wood_signs").finish(output)
    import_module("glass_bottles").finish(output)
    import_module("barrels").finish(output)
    import_module("liquids").finish(output)
    import_module("glass").finish(output)
    import_module("pottery_metal").finish(output)
    import_module("armor").finish(output)
    import_module("metal_utility").finish(output)
    import_module("heating_components").finish(output)
    import_module("mechanical").finish(output)
    copy(ASSETS / "textures/entity/water_wheel/oak.png", target / "textures/entity/water_wheel/oak.png")
    import_module("gems").finish(output)
    import_module("rivers").finish(output)
    import_module("hydrology").generate(output)
    import_module("surface_features").generate(output)
    import_module("weather_snow").generate(output)
    import_module("fishes").finish(output)
    import_module("firepit").finish(output)
    copy(GENERATED / 'data/tfc/damage_type/dehydration.json', output / 'data/tfc/damage_type/dehydration.json')
    # Pottery supplies its own converted blockstate before the general model import.
    blocks.add("pit_kiln")
    import_module("recipes").finish(output, blocks, items)
    import_module("poultry").finish(output)
    import_module("herd").finish(output)
    import_module("pets").finish(output)
    import_module("wild_prey").finish(output)
    import_module("predators").finish(output)
    import_module("bells").finish(output)
    import_module("special_recipes").generate(output, items)
    import_module("vanilla_overrides").generate(output)
    import_module("jars").finish(output)
    import_module("anvil").finish(output, items)
    import_module("stone").generate_advancements(output, blocks, items)
    import_module("fishing_advancements").finish(output, items)
    import_module("wood_signs").editor(output)
    import_module("sound_events").assets(output)
    import_module("javelin").finish(output)
    import_module("item_looks").finish(output)
    import_module("world_entries").generate(output)


if __name__ == '__main__':
    generate(Path(sys.argv[1]).resolve())
