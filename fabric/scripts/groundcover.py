"""Import migration groundcover, fallen-leaf and crop fruit resources."""
from pathlib import Path
from stone import read, write, loot_node

ROOT = Path(__file__).resolve().parents[2] / 'src'
ASSETS = ROOT / 'main/resources/assets/tfc'
TABLES = ROOT / 'main/resources/data/tfc/loot_table/blocks'


# Block and item atlases need distinct sprite names even when sharing the same texture.
ITEM_SPRITES = {
    'rotten_flesh': 'minecraft:item/rotten_flesh',
    'feather': 'minecraft:item/feather',
    'flint': 'minecraft:item/flint',
    'pumice': 'tfc:item/groundcover/pumice',
}
BLOCK_ALIASES = {'block/groundcover/' + name: 'tfc:block/groundcover/item_alias/' + name
                 for name in ITEM_SPRITES}


def generate(output):
    output = Path(output)
    woods = sorted(p.stem for p in (ASSETS / 'blockstates/wood/fallen_leaves').glob('*.json'))
    assert len(woods) == 20
    blocks = {'groundcover/bone', 'groundcover/rotten_flesh', 'groundcover/pinecone',
              'calcite', 'pumpkin', 'melon', 'rotten_pumpkin', 'rotten_melon'}
    blocks.update('groundcover/' + name for name in ('mollusk', 'clam', 'mussel', 'sea_urchin', 'driftwood', 'feather', 'flint', 'guano', 'humus', 'obsidian_shard', 'pumice', 'salt_lick', 'seaweed', 'stick'))
    blocks.update('wood/fallen_leaves/' + wood for wood in woods)
    items = blocks - {'groundcover/bone', 'groundcover/rotten_flesh', 'groundcover/feather', 'groundcover/flint', 'groundcover/salt_lick', 'groundcover/stick', 'rotten_pumpkin', 'rotten_melon'}
    for name in sorted(blocks - {'calcite'}):
        table = read(TABLES / (name + '.json'))
        if name.startswith('rotten_'):
            # GroundFruit marks the resulting item as rotten after normal loot selection.
            for pool in table['pools']:
                for entry in pool['entries']:
                    entry.pop('functions', None)
        table = loot_node(table)
        table['random_sequence'] = 'tfc:blocks/' + name
        write(output / 'data/tfc/loot_table/blocks' / (name + '.json'), table)
    # 26.4's block atlas no longer contains item textures by default.
    atlas = output / 'assets/minecraft/atlases/blocks.json'
    data = read(atlas) if atlas.exists() else {'sources': []}
    for name, sprite in ITEM_SPRITES.items():
        source = {'type': 'minecraft:single', 'resource': sprite, 'sprite': BLOCK_ALIASES['block/groundcover/' + name]}
        if source not in data['sources']:
            data['sources'].append(source)
    write(atlas, data)
    return blocks, items
