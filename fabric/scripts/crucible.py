"""Resources for the upstream crucible and its menu."""
from pathlib import Path
import shutil

ROOT = Path(__file__).resolve().parents[2] / 'src'

def generate(output):
    output = Path(output)
    target = output / 'assets/tfc/textures/gui/crucible.png'
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ROOT / 'main/resources/assets/tfc/textures/gui/crucible.png', target)
    return {'crucible'}, {'crucible'}
