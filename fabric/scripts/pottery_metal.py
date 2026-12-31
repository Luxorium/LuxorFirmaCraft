"""Rendering and item definitions for TFC molten metals."""
import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/tfc"
DATA = Path(__file__).resolve().parents[2] / "src/generated/resources/data/tfc"
COLORS = {
    "bismuth": 0xFF486B72,
    "bismuth_bronze": 0xFF418E4F,
    "black_bronze": 0xFF3B2636,
    "bronze": 0xFF96892E,
    "brass": 0xFF7C5E33,
    "copper": 0xFFB64027,
    "gold": 0xFFDCBF1B,
    "nickel": 0xFF4E4E3C,
    "rose_gold": 0xFFEB7137,
    "silver": 0xFF949495,
    "tin": 0xFF90A4BB,
    "zinc": 0xFFBBB9C4,
    "sterling_silver": 0xFFAC927B,
    "wrought_iron": 0xFF989897,
    "cast_iron": 0xFF989897,
    "pig_iron": 0xFF6A595C,
    "steel": 0xFF5F5F5F,
    "black_steel": 0xFF111111,
    "blue_steel": 0xFF2D5596,
    "red_steel": 0xFF700503,
    "weak_steel": 0xFF111111,
    "weak_blue_steel": 0xFF2D5596,
    "weak_red_steel": 0xFF700503,
    "high_carbon_steel": 0xFF5F5F5F,
    "high_carbon_black_steel": 0xFF111111,
    "high_carbon_blue_steel": 0xFF2D5596,
    "high_carbon_red_steel": 0xFF700503,
    "unknown": 0xFF2F2B27,
}


def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, separators=(",", ":")), encoding="utf-8")


def generate(output):
    assets = Path(output) / "assets/tfc"
    for name in ("molten_metals", "usable_in_ingot_mold", "usable_in_tool_head_mold", "usable_in_bell_mold"):
        target = Path(output) / f"data/tfc/tags/fluid/{name}.json"
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(DATA / f"tags/fluid/{name}.json", target)
    for name in ("molten_still.png", "molten_still.png.mcmeta", "molten_flow.png", "molten_flow.png.mcmeta"):
        target = assets / "textures/block" / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ROOT / "textures/block" / name, target)
    overlay = assets / "textures/item/metal/bucket/overlay.png"
    overlay.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ROOT / "textures/item/metal/bucket/overlay.png", overlay)
    for name in COLORS:
        write(assets / f"models/item/bucket/metal/{name}.json", {
            "parent": "minecraft:item/generated",
            "textures": {"layer0": "minecraft:item/bucket", "layer1": "tfc:item/metal/bucket/overlay"},
        })
    return ({"fluid/metal/" + name for name in COLORS}, {"bucket/metal/" + name for name in COLORS})


def finish(output):
    assets = Path(output) / "assets/tfc"
    for name, color in COLORS.items():
        write(assets / f"models/item/bucket/metal/{name}.json", {
            "parent": "minecraft:item/generated",
            "textures": {"layer0": "minecraft:item/bucket", "layer1": "tfc:item/metal/bucket/overlay"},
        })
        signed = color if color < 2**31 else color - 2**32
        write(assets / f"items/bucket/metal/{name}.json", {"model": {
            "type": "minecraft:model", "model": "tfc:item/bucket/metal/" + name,
            "tints": [{"type": "minecraft:constant", "value": -1}, {"type": "minecraft:constant", "value": signed}],
        }})
