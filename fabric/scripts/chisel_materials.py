"""Generate the original building materials used by chisel recipes."""
from pathlib import Path
import json
from stone import loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
MAIN = ROOT / 'main/resources'


def generate(output):
    output = Path(output)
    soils = ('entisol', 'aridisol', 'oxisol', 'fluvisol', 'andisol', 'podzol', 'alfisol', 'mollisol')
    dyes = ('white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black')
    blocks = {'smooth_mud_bricks', 'aggregate', 'fire_clay_block', 'wattle', 'wattle/unstained'}
    blocks.update('wattle/' + dye for dye in dyes)
    candles = {'candle'} | {'candle/' + dye for dye in dyes}
    candle_cakes = {'candle_cake'} | {'candle_cake/' + dye for dye in dyes}
    blocks.update(candles | candle_cakes | {'cake'})
    def trims(base):
        blocks.update((base, base + '_slab', base + '_stairs', base + '_wall'))
    for soil in soils:
        trims('mud_bricks/' + soil)
        blocks.add('drying_bricks/' + soil)
    for color in ('brown', 'white', 'black', 'red', 'yellow', 'green', 'pink'):
        for kind in ('smooth', 'cut'):
            trims(kind + '_sandstone/' + color)
    for kind in ('raw', 'polished', 'bricks'):
        blocks.add('alabaster/' + kind)
    for dye in dyes:
        blocks.add('alabaster/raw/' + dye)
        for kind in ('polished', 'bricks'):
            trims('alabaster/' + kind + '/' + dye)
    rocks = {path.stem for path in (MAIN / 'assets/tfc/models/item/brick').glob('*.json')}
    anchors = {'rock/rope_anchor/' + rock for rock in rocks}
    items = (blocks - candle_cakes) | {'alabaster_brick', 'daub'} | {'mud_brick/' + soil for soil in soils} | {'brick/' + rock for rock in rocks}
    blocks.update(anchors)
    for name in blocks:
        source = MAIN / 'data/tfc/loot_table/blocks' / (name + '.json')
        if not source.exists() and name == 'cake':
            continue  # Like the upstream cake block, it has no block loot.
        loot = loot_node(json.loads(source.read_text()))
        loot['random_sequence'] = 'tfc:blocks/' + name
        target = output / 'data/tfc/loot_table/blocks' / (name + '.json')
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(json.dumps(loot, separators=(',', ':')))
    # Vanilla flint and steel checks these tags before changing LIT.
    for tag_name, members in (('candles', candles), ('candle_cakes', candle_cakes)):
        target = output / 'data/minecraft/tags/block' / (tag_name + '.json')
        data = json.loads(target.read_text()) if target.exists() else {'values': []}
        for block in sorted(members):
            entry = 'tfc:' + block
            if entry not in data['values']:
                data['values'].append(entry)
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(json.dumps(data, separators=(',', ':')))
    # Vanilla's minecraft:logs tag is present at runtime but has no generated
    # file for the generic importer to inspect, so copy this known recipe.
    recipe = json.loads((ROOT / 'generated/resources/data/tfc/recipe/crafting/wattle.json').read_text())
    recipe['key'] = {key: '#' + value['tag'] if 'tag' in value else value['item'] for key, value in recipe['key'].items()}
    target = output / 'data/tfc/recipe/crafting/wattle.json'
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(recipe, separators=(',', ':')))
    sound_path = output / 'assets/tfc/sounds.json'
    sounds = json.loads(sound_path.read_text()) if sound_path.exists() else {}
    original_sounds = json.loads((MAIN / 'assets/tfc/sounds.json').read_text())
    for effect in ('woven', 'daubed', 'dyed'):
        sounds['block.wattle.' + effect] = original_sounds['block.wattle.' + effect]
    sound_path.parent.mkdir(parents=True, exist_ok=True)
    sound_path.write_text(json.dumps(sounds, separators=(',', ':')))
    return blocks, items
