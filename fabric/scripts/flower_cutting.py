"""Expose the original flower cutting item and its source artwork."""
from pathlib import Path

SOURCE = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/tfc/models/item/flower_cutting.json'


def generate(output):
    if not SOURCE.is_file():
        raise FileNotFoundError('Missing upstream flower cutting model')
    return {'flower_cutting'}
