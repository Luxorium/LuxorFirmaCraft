"""Port source scraping recipes, textures, and render-only block model."""
import json
import shutil
from pathlib import Path
from recipes import DATA, ingredient, provider, read, vanilla_resources, write

SOURCE = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/tfc'


def generate(output, items):
    output = Path(output)
    known = {'tfc:' + name for name in items}
    known.update('minecraft:' + name[len('assets/minecraft/items/'):-5]
                 for name in vanilla_resources() if name.startswith('assets/minecraft/items/') and name.endswith('.json'))
    textures = set()
    count = 0
    for source in sorted((DATA / 'tfc/recipe/scraping').glob('*.json')):
        data = read(source)
        if data.get('type') != 'tfc:scraping' or set(data) - {'type', 'ingredient', 'result', 'result_item', 'input_texture', 'output_texture'}:
            raise ValueError('Unsupported scraping recipe: ' + str(source))
        if ingredient(data['ingredient'], output, known) is None or not provider(data['result'], known, True):
            print('Skipping unregistered scraping recipe ' + source.name)
            continue
        if 'result_item' in data and not provider(data['result_item'], known, True):
            print('Skipping unregistered scraping byproduct ' + source.name)
            continue
        for field in ('input_texture', 'output_texture'):
            texture = data[field]
            if not texture.startswith('tfc:'):
                raise ValueError('Unsupported source texture ' + texture)
            source_texture = SOURCE / 'textures' / (texture[4:] + '.png')
            if not source_texture.is_file(): raise FileNotFoundError(source_texture)
            target = output / 'assets/tfc/textures' / (texture[4:] + '.png')
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source_texture,target)
            textures.add(texture)
        write(output / 'data' / source.relative_to(DATA), data)
        count += 1
    write(output / 'assets/tfc/blockstates/scraping.json', {'variants': {'': {'model': 'tfc:block/scraping'}}})
    write(output / 'assets/tfc/models/block/scraping.json', {'parent': 'minecraft:block/block', 'textures': {'particle': 'tfc:block/scraping/hide/large/raw'}})
    atlas = output / 'assets/minecraft/atlases/blocks.json'
    atlas_data = read(atlas) if atlas.exists() else {'sources': []}
    for texture in sorted(textures):
        if texture.startswith('tfc:item/'):
            old = {'type': 'minecraft:single', 'resource': texture, 'sprite': texture}
            if old in atlas_data['sources']: atlas_data['sources'].remove(old)
            source = {'type': 'minecraft:single', 'resource': texture, 'sprite': 'tfc:block/scraping/' + texture[len('tfc:item/'):]}
            if source not in atlas_data['sources']: atlas_data['sources'].append(source)
    write(atlas,atlas_data)
    print(f'{count} live scraping recipes')
