"""Species sluices and their upstream loot and recipes."""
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
    return blocks,set(blocks)
