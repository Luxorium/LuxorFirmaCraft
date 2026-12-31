"""Expose the sixteen source buoys. Recipes and loot follow from the shared importers."""

COLORS = ('white', 'orange', 'magenta', 'light_blue', 'yellow', 'lime', 'pink', 'gray', 'light_gray', 'cyan',
          'purple', 'blue', 'brown', 'green', 'red', 'black')


def generate(output):
    names = {f'buoy/{color}' for color in COLORS}
    return names, set(names)
