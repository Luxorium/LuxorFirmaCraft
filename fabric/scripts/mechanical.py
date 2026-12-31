"""Adapt the upstream rotation graph and import assets for Fabric machinery."""
from pathlib import Path
import json
import re
import sys

ROOT = Path(__file__).resolve().parents[2] / 'src'
MAIN = ROOT / 'main/resources'
DATA = ROOT / 'generated/resources/data/tfc'
SRC = ROOT / 'main/java/net/dries007/tfc/util/rotation'


def generate_sources(destination):
    destination = Path(destination)
    destination.mkdir(parents=True, exist_ok=True)
    files = ('Node', 'AxleNode', 'SourceNode', 'SinkNode', 'Rotation', 'RotationAccess',
             'RotationNetwork', 'RotationNetworkManager', 'NetworkAction', 'NetworkAddAction')
    for name in files:
        source = (SRC / (name + '.java')).read_text()
        source = re.sub(r'import org\.jetbrains\.annotations\.[^;]+;\n', '', source)
        source = re.sub(r'@(Nullable|NotNull|CheckReturnValue|Contract(?:\([^)]*\))?)\s*', '', source)
        source = source.replace('package net.dries007.tfc.util.rotation;', 'package net.dries007.tfc.fabric.rotation;')
        source = source.replace('import net.dries007.tfc.util.calendar.Calendars;\n', '').replace('import net.dries007.tfc.util.calendar.ICalendar;\n', '')
        source = source.replace('import net.dries007.tfc.util.tracker.WorldTracker;\n', '')
        if name == 'Rotation':
            start = source.index('    static Rotation.Tickable ofFake()')
            end = source.index('    /**', start)
            source = source[:start] + '''    static Rotation.Tickable ofFake()
    {
        return of(Direction.UP, 0f);
    }

''' + source[end:]
            source = source.replace('tag.getFloat("rtAngle")', 'tag.getFloatOr("rtAngle", 0f)').replace('tag.getFloat("rtSpeed")', 'tag.getFloatOr("rtSpeed", 0f)')
        if name == 'RotationNetworkManager':
            source = source.replace('''    public static RotationNetworkManager get(Level level)
    {
        return WorldTracker.get(level).getRotationManager();
    }''', '''    private static final java.util.Map<Level, RotationNetworkManager> LEVELS = new java.util.WeakHashMap<>();
    public static RotationNetworkManager get(Level level) { return LEVELS.computeIfAbsent(level, ignored -> new RotationNetworkManager()); }
    public static void removeLevel(Level level) { RotationNetworkManager manager = LEVELS.remove(level); if (manager != null) manager.clear(); }
    public static void clearAll() { LEVELS.values().forEach(RotationNetworkManager::clear); LEVELS.clear(); }''')
        (destination / (name + '.java')).write_text(source)


FAMILIES = ('axle', 'bladed_axle', 'encased_axle', 'clutch', 'gear_box', 'water_wheel')
COLORS = ('white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan', 'purple', 'blue', 'brown', 'green', 'red', 'black')


def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, separators=(',', ':')))


def generate(output):
    from stone import loot_node
    output = Path(output)
    woods = sorted(path.stem for path in (MAIN / 'assets/tfc/blockstates/wood/axle').glob('*.json'))
    blocks = {f'wood/{family}/{wood}' for family in FAMILIES for wood in woods}
    blocks.update(f'wood/windmill/{wood}' for wood in woods)
    blocks.update(('creative_motor', 'trip_hammer', 'power_loom', 'vane', 'steel_pump'))
    items = set(blocks) | {f'windmill_blade/{color}' for color in COLORS} | {'lattice_windmill_blade', 'rustic_windmill_blade'}
    for name in ('trip_hammer', 'power_loom', 'vane', 'steel_pump'):
        loot = MAIN / 'data/tfc/loot_table/blocks' / (name + '.json')
        write(output / 'data/tfc/loot_table/blocks' / (name + '.json'), loot_node(json.loads(loot.read_text())))
        recipe = json.loads((DATA / 'recipe/crafting' / (name + '.json')).read_text())
        recipe['key'] = {key: value['item'] if 'item' in value else '#' + value['tag'] for key, value in recipe['key'].items()}
        write(output / 'data/tfc/recipe/crafting' / (name + '.json'), recipe)
    for name in ('trip_hammers', 'looms'):
        source = DATA / 'tags/item' / (name + '.json')
        write(output / 'data/tfc/tags/item' / (name + '.json'), json.loads(source.read_text()))
    for suffix in ('', '_lattice', '_rustic'):
        texture = Path('assets/tfc/textures/entity/misc') / ('windmill_blade' + suffix + '.png')
        target = output / texture
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes((MAIN / texture).read_bytes())
    vane_texture = Path('assets/tfc/textures/entity/vane.png')
    (output / vane_texture).parent.mkdir(parents=True, exist_ok=True)
    (output / vane_texture).write_bytes((MAIN / vane_texture).read_bytes())
    for wood in woods:
        # Water-wheel renderers use per-species entity textures rather than block atlas sprites.
        texture = Path('assets/tfc/textures/entity/water_wheel') / (wood + '.png')
        target = output / texture
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes((MAIN / texture).read_bytes())
        path = Path('wood/windmill') / (wood + '.json')
        loot = MAIN / 'data/tfc/loot_table/blocks' / path
        write(output / 'data/tfc/loot_table/blocks' / path, loot_node(json.loads(loot.read_text())))
        # A recovery BlockItem carries unresolved legacy blade inventories intact.
        write(output / 'assets/tfc/models/item' / path, {'parent': f'tfc:block/wood/axle/{wood}'})
    for name in ('lattice_windmill_blade', 'rustic_windmill_blade', 'windmill_blade/white'):
        source = DATA / 'recipe/crafting' / (name + '.json')
        recipe = json.loads(source.read_text())
        recipe['key'] = {k: v['item'] if 'item' in v else '#' + v['tag'] for k, v in recipe['key'].items()}
        write(output / 'data/tfc/recipe/crafting' / (name + '.json'), recipe)
    for relative in ('windmill_blades', 'colored_windmill_blades'):
        source = DATA / 'tags/item' / (relative + '.json')
        write(output / 'data/tfc/tags/item' / (relative + '.json'), json.loads(source.read_text()))
    for family in FAMILIES:
        for wood in woods:
            path = Path('wood') / family / (wood + '.json')
            source = DATA / 'recipe/crafting' / path
            recipe = json.loads(source.read_text())
            if 'key' in recipe:
                recipe['key'] = {k: v['item'] if 'item' in v else '#' + v['tag'] for k, v in recipe['key'].items()}
            if 'ingredients' in recipe:
                recipe['ingredients'] = [v['item'] if 'item' in v else '#' + v['tag'] for v in recipe['ingredients']]
            write(output / 'data/tfc/recipe/crafting' / path, recipe)
            loot = MAIN / 'data/tfc/loot_table/blocks' / path
            write(output / 'data/tfc/loot_table/blocks' / path, loot_node(json.loads(loot.read_text())))
    for namespace, relative in (('tfc', 'axles'), ('c', 'sheets/brass')):
        source = ROOT / 'generated/resources/data' / namespace / 'tags/item' / (relative + '.json')
        write(output / 'data' / namespace / 'tags/item' / (relative + '.json'), json.loads(source.read_text()))
    return blocks, items


def finish(output):
    # The original axles and wheels use animated block entity renderers. These
    # static stand-ins make the physical machine visible until those are ported.
    output = Path(output)
    woods = sorted(path.stem for path in (MAIN / 'assets/tfc/blockstates/wood/axle').glob('*.json'))
    faces = {side: {'texture': '#all'} for side in ('up', 'down', 'north', 'south', 'east', 'west')}
    for wood in woods:
        for family in ('axle', 'bladed_axle'):
            axle = f'tfc:block/wood/{family}/{wood}'
            write(output / f'assets/tfc/blockstates/wood/{family}/{wood}.json', {'variants': {
                'axis=x': {'model': axle, 'y': 90}, 'axis=y': {'model': axle, 'x': 90}, 'axis=z': {'model': axle}}})
        model = {'parent': 'minecraft:block/block', 'textures': {'all': f'tfc:block/wood/planks/{wood}', 'particle': f'tfc:block/wood/planks/{wood}'},
                 'elements': [{'from': [2,7,6], 'to': [14,9,10], 'faces': faces},
                              {'from': [7,2,6], 'to': [9,14,10], 'faces': faces},
                              {'from': [3,3,6], 'to': [13,5,10], 'faces': faces},
                              {'from': [3,11,6], 'to': [13,13,10], 'faces': faces},
                              {'from': [3,5,6], 'to': [5,11,10], 'faces': faces},
                              {'from': [11,5,6], 'to': [13,11,10], 'faces': faces}]}
        write(output / f'assets/tfc/models/block/wood/water_wheel/{wood}.json', model)
        wheel = f'tfc:block/wood/water_wheel/{wood}'
        write(output / f'assets/tfc/blockstates/wood/water_wheel/{wood}.json', {'variants': {'axis=x': {'model': wheel, 'y': 90}, 'axis=z': {'model': wheel}}})
        windmill_model = {'parent': 'minecraft:block/block',
            'textures': {'wood': f'tfc:block/wood/planks/{wood}', 'cloth': 'minecraft:block/white_wool', 'particle': f'tfc:block/wood/planks/{wood}'},
            'elements': [{'from': [6,6,5], 'to': [10,10,11], 'faces': {side: {'texture': '#wood'} for side in faces}},
                         {'from': [7,0,7], 'to': [9,16,9], 'faces': {side: {'texture': '#cloth'} for side in faces}},
                         {'from': [0,7,7], 'to': [16,9,9], 'faces': {side: {'texture': '#cloth'} for side in faces}}]}
        write(output / f'assets/tfc/models/block/wood/windmill/{wood}.json', windmill_model)
        windmill = f'tfc:block/wood/windmill/{wood}'
        write(output / f'assets/tfc/blockstates/wood/windmill/{wood}.json', {'variants': {'axis=x': {'model': windmill, 'y': 90}, 'axis=z': {'model': windmill}}})


if __name__ == '__main__':
    if len(sys.argv) != 3:
        raise SystemExit('usage: mechanical.py <source-root> <output-root>')
    if sys.argv[1] == '--sources':
        generate_sources(Path(sys.argv[2]))
    else:
        SRC = Path(sys.argv[1]) / 'net/dries007/tfc/util/rotation'
        generate_sources(Path(sys.argv[2]) / 'net/dries007/tfc/fabric/rotation')
