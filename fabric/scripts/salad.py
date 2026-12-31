"""Copy original TFC salad interface and expose original food items to the asset importer."""
from pathlib import Path
import shutil

FABRIC = Path(__file__).resolve().parents[1]
ASSETS = FABRIC.parent / 'src/main/resources/assets/tfc'


def generate(output):
    target = Path(output) / 'assets/tfc/textures/gui/salad.png'
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ASSETS / 'textures/gui/salad.png', target)
    return {'food/' + nutrient + '_salad' for nutrient in ('grain', 'fruit', 'vegetables', 'protein', 'dairy')}
