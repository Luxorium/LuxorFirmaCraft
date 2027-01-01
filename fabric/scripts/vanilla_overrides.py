"""Apply the upstream changes to vanilla recipes, textures, names, paintings and damage types."""

import json
import re
import shutil
from pathlib import Path
from zipfile import ZipFile

from recipes import DATA, SOURCE, crafting, read, vanilla_jar, vanilla_resources, write

ASSETS = SOURCE / "main/resources/assets"

PACK = 'resourcepacks/vanilla_names'

DISABLED = {'fabric:load_conditions': [{'condition': 'fabric:not', 'value': {'condition': 'fabric:true'}}]}

# Recipes added to the game after 1.21.1 that belong to a family upstream turns off:
# vanilla tools and armor by material, torches and lanterns, and suspicious stew.
NEWER = tuple([material + '_spear' for material in ('wooden', 'stone', 'copper', 'iron', 'golden', 'diamond')]
    + ['copper_' + name for name in ('axe', 'hoe', 'pickaxe', 'shovel', 'sword', 'boots', 'chestplate', 'helmet', 'leggings', 'torch', 'lantern')])
NEWER_PREFIXES = ('suspicious_stew_from_',)

# Asset files whose 26.4 path differs from 1.21.1.
RENAMED = {
    'textures/entity/shield_base.png': 'textures/entity/shield/shield_base.png',
    'textures/entity/shield_base_nopattern.png': 'textures/entity/shield/shield_base_nopattern.png',
    'textures/item/scute.png': 'textures/item/turtle_scute.png',
}


def recipes(output, items):
    game = vanilla_resources()
    prefix = 'data/minecraft/recipe/'
    vanilla = {name[len(prefix):-5] for name in game if name.startswith(prefix) and name.endswith('.json')}
    source = DATA / 'minecraft/recipe'
    disabled = {path.stem for path in source.glob('*.json') if 'neoforge:false' in path.read_text(encoding='utf-8')}
    replaced = {path.stem for path in source.glob('*.json')} - disabled
    disabled |= {name for name in vanilla if name in NEWER or name.startswith(NEWER_PREFIXES)}
    missing = sorted(name for name in NEWER if game and name not in vanilla)
    if missing:
        raise ValueError('Newer vanilla recipes changed name: ' + ', '.join(missing))
    folder = output / 'data/minecraft/recipe'
    for name in sorted(disabled):
        write(folder / (name + '.json'), DISABLED)
    crafting(output, items, 'minecraft/recipe')
    # Zombies and husks can carry iron spears in 26.4, like the iron swords and shovels upstream takes from them.
    held = output / 'data/tfc/tags/item/disabled_monster_held_items.json'
    values = read(held)['values']
    write(held, {'values': values + ['minecraft:iron_spear']})
    skipped = sorted(name for name in replaced if not (folder / (name + '.json')).exists())
    # The blank disc is outside the port's authorized music scope, so its one vanilla use is too.
    if skipped != ['music_disc_5']:
        raise ValueError('Vanilla recipe replacements were not converted: ' + ', '.join(skipped))
    advancements(output, disabled)
    write(output / 'tfc/vanilla_recipes.json', {'disabled': sorted(disabled & vanilla if vanilla else disabled),
        'replaced': sorted(replaced - set(skipped))})
    print(f'{len(disabled)} vanilla recipes disabled, {len(replaced) - len(skipped)} replaced')


def advancements(output, disabled):
    # Vanilla teaches each recipe through an advancement, which cannot name a recipe that is off.
    folder = 'data/minecraft/advancement/'
    count = 0
    with ZipFile(vanilla_jar()) as jar:
        for name in jar.namelist():
            if not name.startswith(folder) or not name.endswith('.json'):
                continue
            advancement = json.loads(jar.read(name))
            named = {recipe.split(':')[-1] for recipe in advancement.get('rewards', {}).get('recipes', [])}
            if named & disabled:
                if not name.startswith(folder + 'recipes/') or named - disabled:
                    raise ValueError('Advancement also teaches other recipes: ' + name)
                write(output / name, DISABLED)
                count += 1
            else:
                used = {recipe for recipe in re.findall(r'"recipe(?:_id)?": ?"(?:minecraft:)?(\w+)"', json.dumps(advancement))}
                if used & disabled:
                    raise ValueError(f'Advancement needs a disabled recipe: {name} {used & disabled}')
    print(f'{count} recipe unlock advancements disabled')


def assets(output):
    game = vanilla_resources()
    source = ASSETS / 'minecraft'
    copied, skipped = 0, []
    for path in sorted(source.rglob('*')):
        if not path.is_file():
            continue
        name = path.relative_to(source).as_posix()
        # The trim models used a NeoForge loader; 26.4 has its own item definitions for every trim.
        if name.startswith(('models/item/chainmail_', 'models/item/leather_', 'atlases/')):
            continue
        # Language files are read under any namespace that a mod supplies.
        if not name.startswith('lang/') and name != 'models/item/slime_block.json':
            name = RENAMED.get(name, name)
            if game and 'assets/minecraft/' + name not in game:
                skipped.append(name)
                continue
        # The game reads its own names from the class path, where a file here would hide them all.
        target = output / (PACK if name.startswith('lang/') else '') / 'assets/minecraft' / name
        if target.exists():
            raise ValueError('Vanilla asset is already supplied: ' + name)
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(path, target)
        copied += 1
    for name in ('flower_pot', 'glue_block'):
        target = output / 'assets/tfc/models/block' / (name + '.json')
        if not target.exists():
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ASSETS / 'tfc/models/block' / (name + '.json'), target)
    shutil.copyfile(ASSETS / 'tfc/textures/block/glue_block.png', output / 'assets/tfc/textures/block/glue_block.png')
    write(output / 'assets/minecraft/items/slime_block.json',
        {'model': {'type': 'minecraft:model', 'model': 'tfc:block/glue_block'}})
    write(output / PACK / 'pack.mcmeta', {'pack': {'description': 'TerraFirmaCraft names for vanilla items', 'min_format': 104, 'max_format': 104}})
    print(f'{copied} vanilla asset replacements, no longer used by the game: ' + ', '.join(skipped))


def registries(output):
    for folder in ('painting_variant', 'damage_type'):
        for path in sorted((DATA / 'tfc' / folder).glob('*.json')):
            target = output / 'data/tfc' / folder / path.name
            if not target.exists():
                write(target, read(path))
    shutil.copytree(ASSETS / 'tfc/textures/painting', output / 'assets/tfc/textures/painting', dirs_exist_ok=True)


def plant_speeds(output):
    text = (SOURCE / 'main/java/net/dries007/tfc/common/blocks/plant/Plant.java').read_text(encoding='utf-8')
    speeds = {name.lower(): float(value) for name, value in re.findall(r'^    ([A-Z_0-9]+)\(BlockType\.\w+, ([0-9.]+)[fF]', text, re.M)}
    if len(speeds) != len(re.findall(r'^    [A-Z_0-9]+\(', text, re.M)):
        raise ValueError('Unread plant movement values')
    write(output / 'tfc/geology/plant_speeds.json', speeds)


def particles(output):
    shutil.copytree(ASSETS / 'tfc/particles', output / 'assets/tfc/particles', dirs_exist_ok=True)
    shutil.copyfile(ASSETS / 'tfc/stars.json', output / 'assets/tfc/stars.json')
    for folder, names in (('colormap', ('sky', 'fog', 'water_fog')), ('environment', [f'{kind}_{i}' for kind in ('rain', 'snow') for i in range(4)])):
        (output / 'assets/tfc/textures' / folder).mkdir(parents=True, exist_ok=True)
        for name in names:
            shutil.copyfile(ASSETS / f'tfc/textures/{folder}/{name}.png', output / f'assets/tfc/textures/{folder}/{name}.png')
    shutil.copytree(ASSETS / 'tfc/textures/particle', output / 'assets/tfc/textures/particle', dirs_exist_ok=True)


def generate(output):
    # recipes() runs from recipes.finish, which knows every registered item.
    assets(output)
    registries(output)
    plant_speeds(output)
    particles(output)
