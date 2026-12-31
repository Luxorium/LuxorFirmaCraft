"""Expose the source lobster trap and its loot damage type."""
from pathlib import Path
import shutil

SOURCE=Path(__file__).resolve().parents[2] / 'src'


def generate(output):
    output=Path(output)
    source=SOURCE / 'generated/resources/data/tfc/damage_type/lobster_trap.json'
    target=output / 'data/tfc/damage_type/lobster_trap.json'
    target.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(source,target)
    return {'lobster_trap'}, {'lobster_trap'}
