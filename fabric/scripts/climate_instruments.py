"""Import placed climate instruments, item heating values and brass returns."""
from pathlib import Path
import shutil
from stone import DATA, UPSTREAM, loot_node, read, write

NAMES = ('anemometer', 'thermometer', 'calendar_clock')


def generate(directory):
    output = Path(directory)
    blocks = set(NAMES)
    texture_output = output / 'assets/tfc/textures/entity'
    texture_output.mkdir(parents=True, exist_ok=True)
    for name in ('anemometer', 'calendar_clock', 'calendar_clock_month'):
        shutil.copyfile(UPSTREAM / f'main/resources/assets/tfc/textures/entity/{name}.png', texture_output / f'{name}.png')
    # Other heating paths use Metals.melt and Metals.heat as well as the data
    # managers; include the same upstream definitions in that fallback table.
    path = output / 'tfc/metals.json'
    metals = read(path)
    for name in NAMES:
        heating = read(DATA / f'tfc/recipe/heating/{name}.json')
        heat = read(DATA / f'tfc/tfc/item_heat/{name}.json')
        fluid = heating['result_fluid']
        metals['melts'][name] = {'metal': fluid['id'].removeprefix('tfc:metal/'),
                                  'amount': fluid['amount'], 'temperature': heating['temperature']}
        metals['items'][name] = {'capacity': heat['heat_capacity'],
                                  'forgingTemperature': heat['forging_temperature'],
                                  'weldingTemperature': heat['welding_temperature']}
        loot = loot_node(read(UPSTREAM / f'main/resources/data/tfc/loot_table/blocks/{name}.json'))
        loot['random_sequence'] = f'tfc:blocks/{name}'
        write(output / f'data/tfc/loot_table/blocks/{name}.json', loot)
    write(path, metals)
    return blocks, set(blocks)
