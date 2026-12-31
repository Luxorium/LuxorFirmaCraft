"""Install the original jug-blow and ceramic-break sound effects."""
import json
from pathlib import Path
import shutil

ASSETS = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/tfc'


def generate(output):
    target = Path(output) / 'assets/tfc'
    sounds = target / 'sounds.json'
    events = json.loads(sounds.read_text(encoding='utf-8')) if sounds.exists() else {}
    events['item.jug.blow'] = {'subtitle': 'subtitles.item.tfc.jug.blow', 'sounds': ['tfc:item/jug/blow1']}
    events['item.ceramic.break'] = {'subtitle': 'subtitles.item.tfc.ceramic.break', 'sounds': ['tfc:item/ceramic/break1']}
    sounds.parent.mkdir(parents=True, exist_ok=True)
    sounds.write_text(json.dumps(events, indent=2) + '\n', encoding='utf-8')
    for name in ('item/jug/blow1.ogg', 'item/ceramic/break1.ogg'):
        source, dest = ASSETS / 'sounds' / name, target / 'sounds' / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, dest)
    return set(), set()
