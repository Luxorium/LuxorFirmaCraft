"""Species sluices and dedicated upstream deposit loot with the sluice condition true."""
from pathlib import Path
from stone import read, write, loot_node

ROOT=Path(__file__).resolve().parents[2]/'src'
ASSETS=ROOT/'main/resources/assets/tfc'
MAIN=ROOT/'main/resources/data/tfc/loot_table'
DATA=ROOT/'generated/resources/data'


def generate(output):
    output=Path(output)
    woods=sorted(p.stem for p in (ASSETS/'blockstates/wood/sluice').glob('*.json'))
    assert len(woods)==20
    blocks={'wood/sluice/'+wood for wood in woods}
    for name in sorted(blocks):
        table=loot_node(read(MAIN/'blocks'/(name+'.json')))
        table['random_sequence']='tfc:blocks/'+name
        write(output/'data/tfc/loot_table/blocks'/(name+'.json'),table)
        recipe=read(DATA/'tfc/recipe/crafting'/(name+'.json'))
        recipe['key']={k:v['item'] if 'item' in v else '#'+v['tag'] for k,v in recipe['key'].items()}
        write(output/'data/tfc/recipe/crafting'/(name+'.json'),recipe)
    copied=set()
    for path in sorted((DATA/'tfc/tfc/deposit').glob('*/*.json')):
        location=read(path)['loot_table']
        if not location.startswith('tfc:'): continue
        original=location[4:]
        if original in copied: continue
        copied.add(original)
        table=read(MAIN/(original+'.json'))
        # The same alternatives are retained, but every sluice condition is true.
        def convert(node):
            if isinstance(node,list): return [convert(x) for x in node]
            if not isinstance(node,dict): return node
            return {k:convert([v for v in value if v.get('condition')!='tfc:is_sluice']) if k=='conditions' else convert(value) for k,value in node.items()}
        write(output/'data/tfc/loot_table/sluice'/(original+'.json'),loot_node(convert(table)))
    return blocks,set(blocks)
