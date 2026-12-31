"""Original basket item and crafting recipe."""
from pathlib import Path
from stone import read,write

ROOT=Path(__file__).resolve().parents[2]/'src'
DATA=ROOT/'generated/resources/data/tfc/recipe/crafting/basket.json'

def generate(output):
    output=Path(output)
    recipe=read(DATA)
    recipe['key']={key: value['item'] if 'item' in value else '#'+value['tag'] for key,value in recipe['key'].items()}
    write(output/'data/tfc/recipe/crafting/basket.json',recipe)
    return set(),{'basket'}
