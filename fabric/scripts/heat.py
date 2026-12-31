"""Share the upstream heat algorithms, retaining the upstream configuration defaults."""
from pathlib import Path
import re
import sys

source = Path(sys.argv[1]) / 'net/dries007/tfc'
target = Path(sys.argv[2]) / 'net/dries007/tfc/fabric'
target.mkdir(parents=True, exist_ok=True)
config = (source / 'config/ServerConfig.java').read_text()
heat = (source / 'common/component/heat/HeatCapability.java').read_text()
methods = re.findall(r'^    public static float (?:adjustTemp(?:Towards)?|adjustDeviceTemp|targetDeviceTemp)\(.*?^    }', heat, re.M | re.S)
if len(methods) != 6:
    raise ValueError('Check the upstream heat methods')
addition = re.search(r'^    public static void addTemp\(IHeat instance, float targetTemperature, float modifier\).*?^    }', heat, re.M | re.S)[0]
addition = addition.replace('void addTemp(IHeat instance,', 'float addTemp(float initialTemperature, float heatCapacity,')
addition = addition.replace('        final float initialTemperature = instance.getTemperature();\n', '')
addition = addition.replace('instance.getHeatCapacity()', 'heatCapacity')
addition = addition[:addition.index('        if (newTemperature > initialTemperature)')] + '        return Math.max(initialTemperature, newTemperature);\n    }'
methods.append(addition)
code = heat[:heat.index('package ')] + 'package net.dries007.tfc.fabric;\n\nfinal class HeatCapability\n{\n'
code += '\n\n'.join(methods) + '\n}\n'
for name in ('itemCoolingModifier', 'deviceHeatingModifier', 'itemHeatingModifier'):
    if not re.search(r'\.define\("' + name + '", ([0-9.]+),', config):
        raise ValueError('Missing upstream heat setting ' + name)
    code = code.replace(f'TFCConfig.SERVER.{name}.get().floatValue()', f'((float) HeatConfig.get().{name}())')
    code = code.replace(f'TFCConfig.SERVER.{name}.get()', f'HeatConfig.get().{name}()')
(target / 'HeatCapability.java').write_text(code)
