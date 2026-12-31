"""Copy original pile visuals, loot and weather placement tags."""
from pathlib import Path
from stone import DATA, UPSTREAM, read, write, loot_node


def generate(directory):
    output = Path(directory)
    for name in ('snow_pile', 'ice_pile'):
        write(output / f'assets/tfc/blockstates/{name}.json', read(UPSTREAM / f'main/resources/assets/tfc/blockstates/{name}.json'))
        loot = loot_node(read(UPSTREAM / f'main/resources/data/tfc/loot_table/blocks/{name}.json'))
        loot['random_sequence'] = f'tfc:blocks/{name}'
        write(output / f'data/tfc/loot_table/blocks/{name}.json', loot)
    # 26.4 has no item model for ice; its item draws the block model.
    write(output / 'assets/tfc/models/item/ice_pile.json', {'parent': 'minecraft:block/ice'})
    for name in ('can_be_snow_piled', 'can_be_ice_piled', 'converts_to_humus', 'no_icicle_generation'):
        source = DATA / f'tfc/tags/block/{name}.json'
        if source.exists():
            # Preserve optional references to upstream blocks that have not yet been ported.
            write(output / f'data/tfc/tags/block/{name}.json', {'values': [
                {'id': value, 'required': False} if isinstance(value, str) else value
                for value in read(source)['values']]})
    # The upstream weather tags reference these shared leaf and loose-stone tags.
    for namespace, name in (('tfc', 'fallen_leaves'), ('c', 'stones/loose')):
        source = DATA / f'{namespace}/tags/block/{name}.json'
        if source.exists():
            path = output / f'data/{namespace}/tags/block/{name}.json'
            existing = read(path) if path.exists() else {'values': []}
            existing.setdefault('values', []).extend({'id': value, 'required': False} if isinstance(value, str) else value
                                                      for value in read(source)['values'])
            write(path, existing)
