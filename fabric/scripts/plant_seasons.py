"""Preserve the six original seasonal models and the source plant timing data."""
import json
import re
import shutil
from pathlib import Path

PHASES = ('blooming', 'seeding', 'dying', 'dormant', 'sprouting', 'budding')
MAIN = Path(__file__).resolve().parents[2] / 'src/main'

def expand_model(name, data, target, pending, store):
    """Called by resources.import_assets while visiting each tfc:plant model."""
    for phase in PHASES:
        path = name + '__season_' + phase
        store(target / 'models' / (path + '.json'), data[phase])
        pending.add(path)
    return data['blooming']

def item_tints(items):
    """Items that TFC colors with a fixed sample of the grass or foliage color map."""
    text = (MAIN / 'java/net/dries007/tfc/common/blocks/plant/Plant.java').read_text(encoding='utf-8')
    names = re.search(r'ITEM_TINTED_PLANTS = EnumSet\.of\((.*?)\);', text, re.S).group(1).replace(' ', '').split(',')
    vines = set(re.findall(r'^    ([A-Z_]+)\(BlockType\.VINE\b', text, re.M))
    tints = {'plant/' + name.lower(): 'foliage' if name in vines else 'grass' for name in names}
    for name in items:
        if name.startswith(('wood/leaves/', 'wood/fallen_leaves/')) or name.endswith('_krummholz'):
            tints[name] = 'foliage'
    return tints

def trees():
    """Whether each tree is a conifer, when it blooms, and its row in the autumn color map."""
    text = (MAIN / 'java/net/dries007/tfc/common/blocks/wood/Wood.java').read_text(encoding='utf-8')
    found = re.findall(r'^    ([A-Z_]+)\((true|false), ([\d.]+)f?, MapColor\.\w+, MapColor\.\w+, \d+, (\d+)\)', text, re.M)
    if len(found) != 20: raise ValueError('Could not parse original wood definitions')
    return {name.lower(): [conifer == 'true', float(offset), int(row)] for name, conifer, offset, row in found}

def generate(output):
    text = (MAIN / 'java/net/dries007/tfc/common/blocks/plant/Plant.java').read_text(encoding='utf-8')
    values = {}
    def enum_set(name):
        match = re.search(name + r' = EnumSet\.of\((.*?)\);', text, re.S)
        return set(match.group(1).replace(' ', '').split(','))
    tinted, foliage, water = (enum_set(name) for name in ('BLOCK_TINTED_PLANTS', 'FOLIAGE_COLOR_PLANTS', 'WATER_COLOR_PLANTS'))
    foliage_types = {'WEEPING', 'WEEPING_TOP', 'FLOATING_FRESH', 'FLOATING', 'WATER_FRESH', 'GRASS_WATER_FRESH', 'GRASS_WATER', 'TWISTING', 'TWISTING_TOP', 'TWISTING_SOLID', 'TWISTING_SOLID_TOP'}
    for name, arguments in re.findall(r'^    ([A-Z_]+)\(BlockType\.([^\n]+?)\),?$', text, re.M):
        args = [v.strip() for v in arguments.split(',')]
        wet = len(args) > 2 and args[2] == 'true'
        timing = [-0.124, 0.25, 0.42, 0.5, 0.75, 0.88] if len(args) < 9 else [float(v.rstrip('fF')) for v in args[3:9]]
        hours = [int(x) for x in args[9:11]] if len(args) >= 11 else [0, 0]
        kind = args[0]
        tint = None
        if name in tinted:
            tint = ('water' if name in water else 'tall_grass' if kind in ('TALL_GRASS','SHORT_GRASS') and name not in foliage
                    else 'seasonal' if kind == 'VINE' else 'foliage' if kind in foliage_types or name in foliage else 'grass')
        values['plant/' + name.lower()] = {'wet': wet, 'timing': timing, 'hours': hours, 'tint': tint}
    if len(values) < 170: raise ValueError('Could not parse original plant season definitions')
    texture_root = Path(output) / 'assets/tfc/textures/colormap'
    texture_root.mkdir(parents=True, exist_ok=True)
    for name in ('grass', 'tall_grass', 'foliage', 'foliage_fall', 'water'):
        shutil.copy2(MAIN / ('resources/assets/tfc/textures/colormap/' + name + '.png'), texture_root / (name + '.png'))
    path = Path(output) / 'tfc/geology/plant_seasons.json'
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(values,separators=(',',':')) + '\n',encoding='utf-8')
    (path.parent / 'tree_seasons.json').write_text(json.dumps(trees(),separators=(',',':')) + '\n',encoding='utf-8')
    model_root = MAIN / 'resources/assets/tfc/models'
    models = []
    for model in (model_root / 'block/plant').rglob('*.json'):
        if json.loads(model.read_text(encoding='utf-8')).get('loader') == 'tfc:plant':
            models.append('tfc:' + str(model.relative_to(model_root).with_suffix('')))
    manifest = Path(output) / 'tfc/geology/plant_season_models.json'
    manifest.write_text(json.dumps({'models': sorted(models)},separators=(',',':')) + '\n',encoding='utf-8')

