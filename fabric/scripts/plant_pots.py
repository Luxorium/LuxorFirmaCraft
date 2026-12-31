"""Import potted versions of plants that are already registered in this port."""
from pathlib import Path
import re
from stone import UPSTREAM, loot_node, read, write

TREES = ('cherry', 'green_apple', 'lemon', 'olive', 'orange', 'peach', 'plum', 'red_apple')
KRUMMHOLZ = ('aspen', 'douglas_fir', 'pine', 'spruce', 'white_cedar')

def generate(output, terrestrial):
    output = Path(output)
    text = (UPSTREAM / 'main/java/net/dries007/tfc/common/blocks/plant/Plant.java').read_text(encoding='utf-8')
    special = set(re.search(r'SPECIAL_POTTED_PLANTS = EnumSet\.of\((.*?)\);', text, re.S).group(1).replace(' ', '').split(','))
    allowed = {'STANDARD', 'FLOWERBED', 'DRY', 'DEAD_BUSH', 'CACTUS_FLOWER', 'BAMBOO'}
    entries = {}
    for key, kind in terrestrial.items():
        name = key.removeprefix('plant/')
        if kind in allowed or name.upper() in special:
            entries['plant/potted/' + name] = key
    entries['plant/potted/banana_sapling'] = 'plant/banana_sapling'
    for name in TREES:
        entries['plant/potted/' + name + '_sapling'] = 'plant/' + name + '_sapling'
    for name in KRUMMHOLZ:
        entries['plant/potted/' + name + '_krummholz'] = 'plant/' + name + '_krummholz'
    assets = UPSTREAM / 'main/resources/assets/tfc'
    for path in sorted(entries):
        assert (assets / 'blockstates' / (path + '.json')).is_file(), path
        key = Path('data/tfc/loot_table/blocks') / (path + '.json')
        table = loot_node(read(UPSTREAM / 'main/resources' / key))
        table['random_sequence'] = 'tfc:blocks/' + path
        write(output / key, table)
    write(output / 'tfc/geology/plant_pots.json', entries)
    return set(entries)
