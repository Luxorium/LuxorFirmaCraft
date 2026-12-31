"""Check that every generated blockstate, item definition and model refers to files that exist.

Usage: python3 scripts/validate_assets.py MINECRAFT_JAR [RESOURCES]
"""
from pathlib import Path
import json
import sys
import zipfile

ROOT = Path(__file__).resolve().parent.parent


def validate(jar, resources):
    assets = Path(resources) / 'assets'
    vanilla = set(zipfile.ZipFile(jar).namelist())

    def split(name):
        namespace, _, path = name.rpartition(':')
        return namespace or 'minecraft', path

    def exists(kind, name, suffix):
        namespace, path = split(name)
        relative = f'{namespace}/{kind}/{path}{suffix}'
        return (assets / relative).exists() or 'assets/' + relative in vanilla

    # Atlases can rename a texture or recolor it for every armor trim material.
    sprites = set()
    for file in assets.glob('*/atlases/*.json'):
        for source in json.loads(file.read_text(encoding='utf-8'))['sources']:
            if 'sprite' in source:
                sprites.add(source['sprite'])
            for texture in source.get('textures', []) if 'permutations' in source else []:
                sprites.update(f'{texture}{source.get("separator", "_")}{name}' for name in source['permutations'])
    sprites = {':'.join(split(name)) for name in sprites}

    checked, problems = 0, []

    def check(ok, file, kind, name):
        nonlocal checked
        checked += 1
        if not ok:
            problems.append(f'{file.relative_to(assets)}: missing {kind} {name}')

    def models(node, file):
        if isinstance(node, dict):
            for key, value in node.items():
                if key == 'model' and isinstance(value, str):
                    check(value.startswith('builtin/') or exists('models', value, '.json'), file, 'model', value)
                else:
                    models(value, file)
        elif isinstance(node, list):
            for value in node:
                models(value, file)

    for folder in ('blockstates', 'items'):
        for file in sorted(assets.glob(f'*/{folder}/**/*.json')):
            models(json.loads(file.read_text(encoding='utf-8')), file)
    for file in sorted(assets.glob('*/models/**/*.json')):
        model = json.loads(file.read_text(encoding='utf-8'))
        parent = model.get('parent')
        if parent:
            check(split(parent)[1].startswith('builtin/') or exists('models', parent, '.json'), file, 'parent', parent)
        for texture in (model.get('textures') or {}).values():
            texture = texture.get('sprite', '#') if isinstance(texture, dict) else texture
            if not texture.startswith('#'):
                check(':'.join(split(texture)) in sprites or exists('textures', texture, '.png'), file, 'texture', texture)
    return checked, problems


if __name__ == '__main__':
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    total, missing = validate(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else ROOT / 'build/resources/main')
    print(f'{total} asset references, {len(missing)} missing')
    if missing:
        sys.exit('\n'.join(missing[:50]))
