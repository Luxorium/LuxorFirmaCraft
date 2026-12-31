"""Package the saved-world berry and fruit tree blocks with upstream loot."""
from pathlib import Path
from stone import UPSTREAM, loot_node, read, write

BERRIES = ('blackberry', 'blueberry', 'elderberry', 'raspberry')
TREES = ('cherry', 'green_apple', 'lemon', 'olive', 'orange', 'peach', 'plum', 'red_apple')
STATIONARY = ('snowberry', 'bunchberry', 'gooseberry', 'cloudberry', 'strawberry', 'wintergreen_berry', 'cranberry')


def generate(output):
    output = Path(output)
    bushes = {'plant/' + name + '_bush' for name in (*BERRIES, *STATIONARY)}
    canes = {'plant/' + name + '_bush_cane' for name in BERRIES}
    branches = {'plant/' + name + suffix for name in TREES
                for suffix in ('_branch', '_growing_branch')}
    foliage = {'plant/' + name + suffix for name in TREES
               for suffix in ('_leaves', '_sapling')}
    blocks = bushes | canes | branches | foliage | {'plant/dead_berry_bush', 'plant/dead_cane', 'plant/banana_plant', 'plant/dead_banana_plant', 'plant/banana_sapling'}
    items = bushes | foliage | {'plant/banana_sapling'}
    assets = UPSTREAM / 'main/resources/assets/tfc'
    for name in sorted(blocks):
        assert (assets / 'blockstates' / (name + '.json')).is_file(), name
        path = Path('data/tfc/loot_table/blocks') / (name + '.json')
        loot = loot_node(read(UPSTREAM / 'main/resources' / path))
        loot['random_sequence'] = 'tfc:blocks/' + name
        write(output / path, loot)
    for name in items:
        assert (assets / 'models/item' / (name + '.json')).is_file(), name
    return blocks, items
