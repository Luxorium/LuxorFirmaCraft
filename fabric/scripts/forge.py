"""Charcoal pile and forge tags, loot and screen resources."""
from pathlib import Path
import json
import shutil

ROOT = Path(__file__).resolve().parents[2] / 'src'
DATA = ROOT / 'generated/resources/data/tfc'
ASSETS = ROOT / 'main/resources/assets/tfc'


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, separators=(',', ':')), encoding='utf-8')


def generate(output):
    output = Path(output)
    gui = output / 'assets/tfc/textures/gui/charcoal_forge.png'
    gui.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ASSETS / 'textures/gui/charcoal_forge.png', gui)
    for kind, name in (('block', 'charcoal_forge_insulation'), ('block', 'charcoal_forge_invisible'), ('block', 'bloomery_insulation'),
                       ('block', 'insulation'), ('item', 'forge_fuel')):
        tag = json.loads((DATA / f'tags/{kind}/{name}.json').read_text())
        # The crucible is supplied separately and may not be registered yet.
        if name in ('charcoal_forge_invisible', 'insulation'):
            tag['values'] = [{'id': value, 'required': False} for value in tag['values']]
        if name == 'insulation':
            # Some optional common parent tags are not emitted by this port;
            # include their upstream concrete members without making missing blocks fatal.
            common = ROOT / 'generated/resources/data/c/tags/block'
            for leaf in ('stones/raw', 'stones/hardened', 'stones/smooth', 'cobblestones/normal', 'cobblestones/mossy', 'sandstone/blocks'):
                source = common / (leaf + '.json')
                if source.exists():
                    for value in json.loads(source.read_text())['values']:
                        if isinstance(value, str):
                            tag['values'].append({'id': value, 'required': False})
        write(output / f'data/tfc/tags/{kind}/{name}.json', tag)
    write(output / 'data/tfc/loot_table/blocks/charcoal_pile.json', {
        'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'minecraft:charcoal', 'modifier': [
            {'type': 'minecraft:set_count', 'count': layers,
             'condition': {'type': 'minecraft:match_block', 'blocks': 'tfc:charcoal_pile', 'state': {'layers': str(layers)}}} for layers in range(2, 9)]}],
            'condition': {'type': 'minecraft:survives_explosion'}}]})
    write(output / 'assets/tfc/items/charcoal_forge_recovery.json', {'model': {'type': 'minecraft:model', 'model': 'minecraft:item/paper'}})
    write(output / 'assets/tfc/items/bloom_recovery.json', {'model': {'type': 'minecraft:model', 'model': 'minecraft:item/paper'}})
    write(output / 'data/tfc/loot_table/blocks/bloomery.json', {
        'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'tfc:bloomery'}],
                                             'condition': {'type': 'minecraft:survives_explosion'}}]})
    for path in (DATA / 'recipe/bloomery').glob('*.json'):
        write(output / 'data/tfc/recipe/bloomery' / path.name, json.loads(path.read_text()))
    crafting = json.loads((DATA / 'recipe/crafting/bloomery.json').read_text())
    crafting['key'] = {key: value.get('item', '#' + value.get('tag', '')) for key, value in crafting['key'].items()}
    write(output / 'data/tfc/recipe/crafting/bloomery.json', crafting)
    for name in ('fire_bricks', 'reinforced_fire_bricks_from_iron', 'reinforced_fire_bricks_from_steel'):
        recipe = json.loads((DATA / f'recipe/crafting/{name}.json').read_text())
        convert = lambda value: value['item'] if 'item' in value else '#' + value['tag']
        if 'key' in recipe:
            recipe['key'] = {key: convert(value) for key, value in recipe['key'].items()}
        else:
            recipe['ingredients'] = [convert(value) for value in recipe['ingredients']]
        write(output / f'data/tfc/recipe/crafting/{name}.json', recipe)
    for name in ('fire_bricks', 'reinforced_fire_bricks'):
        write(output / f'data/tfc/loot_table/blocks/{name}.json', {
            'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'tfc:' + name}],
                                                 'condition': {'type': 'minecraft:survives_explosion'}}]})
    pickaxe_path = output / 'data/minecraft/tags/block/mineable/pickaxe.json'
    pickaxe = json.loads(pickaxe_path.read_text()) if pickaxe_path.exists() else {'values': []}
    for name in ('fire_bricks', 'reinforced_fire_bricks', 'bloomery', 'bloom'):
        if 'tfc:' + name not in pickaxe['values']:
            pickaxe['values'].append('tfc:' + name)
    write(pickaxe_path, pickaxe)
    bronze_tag = DATA / 'tags/item/double_sheets/any_bronze.json'
    write(output / 'data/tfc/tags/item/double_sheets/any_bronze.json', json.loads(bronze_tag.read_text()))
    return {'charcoal_pile', 'charcoal_forge', 'bloomery', 'bloom', 'molten', 'fire_bricks', 'reinforced_fire_bricks'}, {'raw_iron_bloom', 'refined_iron_bloom', 'bloomery', 'mortar', 'fire_bricks', 'reinforced_fire_bricks'}
