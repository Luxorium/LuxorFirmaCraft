"""Install original dynamic crafting and data-driven lumber recipes."""
from pathlib import Path
from recipes import DATA, ingredient, provider, read, vanilla_resources, write


def generate(output, items):
    output = Path(output)
    for name, kind in (('food_combining', 'tfc:food_combining'), ('casting', 'tfc:casting_crafting')):
        source = DATA / 'tfc/recipe/crafting' / (name + '.json')
        data = read(source)
        if data != {'type': kind}:
            raise ValueError('Unsupported upstream special crafting recipe: ' + str(source))
        write(output / 'data' / source.relative_to(DATA), data)

    # Prepare and validate the entire family before replacing the earlier
    # all-in-one saw recipe. Source IDs and tags then remain datapack-editable.
    known = {'tfc:' + item for item in items}
    known.update('minecraft:' + path[len('assets/minecraft/items/'):-5] for path in vanilla_resources()
                 if path.startswith('assets/minecraft/items/') and path.endswith('.json'))
    recipes = []
    for source in sorted((DATA / 'tfc/recipe/crafting/wood/lumber').glob('*.json')):
        data = read(source)
        fields = {'type', 'ingredients', 'primary_ingredient', 'remainder', 'result'}
        if set(data) != fields or data['type'] != 'tfc:advanced_shapeless_crafting':
            raise ValueError('Unsupported lumber recipe: ' + str(source))
        inputs = [ingredient(value, output, known) for value in data['ingredients']]
        primary = ingredient(data['primary_ingredient'], output, known)
        if (not inputs or any(value is None for value in inputs) or primary is None
                or not provider(data['result'], known, True, True) or not provider(data['remainder'], known, False)):
            raise ValueError('Unavailable or unsupported lumber recipe: ' + str(source))
        data['ingredients'] = inputs
        data['primary_ingredient'] = primary
        recipes.append((output / 'data' / source.relative_to(DATA), data))
    if not recipes:
        raise ValueError('No original lumber recipes found')
    for target, data in recipes:
        write(target, data)
    (output / 'data/tfc/recipe/wood/sawing.json').unlink(missing_ok=True)
    print(f'{len(recipes)} source lumber crafting recipes')
