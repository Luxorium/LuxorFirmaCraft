"""Share the upstream heat algorithms, retaining the upstream configuration defaults."""
from pathlib import Path
import re
import sys

source = Path(sys.argv[1]) / 'net/dries007/tfc'
target = Path(sys.argv[2]) / 'net/dries007/tfc/fabric'
target.mkdir(parents=True, exist_ok=True)
config = (source / 'config/ServerConfig.java').read_text()
heat = (source / 'common/component/heat/HeatCapability.java').read_text()
methods = re.findall(r'^    public static float adjustTemp(?:Towards)?\(.*?^    }', heat, re.M | re.S)
if len(methods) != 4:
    raise ValueError('Check the upstream heat methods')
code = heat[:heat.index('package ')] + 'package net.dries007.tfc.fabric;\n\nfinal class HeatCapability\n{\n'
code += '\n\n'.join(methods) + '\n}\n'
for name in ('itemCoolingModifier', 'deviceHeatingModifier'):
    default = re.search(r'\.define\("' + name + '", ([0-9.]+),', config)[1]
    code = code.replace(f'TFCConfig.SERVER.{name}.get().floatValue()', default + 'f')
    code = code.replace(f'TFCConfig.SERVER.{name}.get()', default)
(target / 'HeatCapability.java').write_text(code)
