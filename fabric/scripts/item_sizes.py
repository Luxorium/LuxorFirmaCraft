"""Adapt TFC size, weight and container-sizing classes for the target item API."""
from pathlib import Path
import re
import sys


def port_sizes(upstream, target):
    source = Path(upstream) / 'net/dries007/tfc/common/component/size'
    output = Path(target) / 'net/dries007/tfc/fabric/common/component/size'
    output.mkdir(exist_ok=True, parents=True)

    def emit(name, code):
        code = code.replace('package net.dries007.tfc.common.', 'package net.dries007.tfc.fabric.common.')
        (output / name).write_text(code, encoding='utf-8')

    for name in ('Size', 'Weight'):
        code = (source / f'{name}.java').read_text()
        code = code.replace('import net.dries007.tfc.network.StreamCodecs;', 'import net.minecraft.network.codec.ByteBufCodecs;')
        code = code.replace(f'StreamCodecs.forEnum({name}::values)', f'ByteBufCodecs.enumCodec({name}.class, {name}::ordinal)')
        emit(name + '.java', code)

    emit('IItemSize.java', (source / 'IItemSize.java').read_text())
    # Ingredients have no EMPTY sentinel on this version. Only the four in-memory
    # default sizes omit ingredients, and are never serialized as recipe data.
    definition = (source / 'ItemSizeDefinition.java').read_text()
    emit('ItemSizeDefinition.java', definition.replace('this(Ingredient.EMPTY,', 'this(null,'))

    manager = (source / 'ItemSizeManager.java').read_text()
    manager = manager.replace('net.dries007.tfc.', 'net.dries007.tfc.fabric.')
    manager = manager.replace('net.dries007.tfc.fabric.util.Helpers', 'net.dries007.tfc.fabric.LFC')
    manager = manager.replace('Helpers.identifier(', 'LFC.id(')
    manager = re.sub(r'^import net\.minecraft\.world\.item\.(?:AnimalArmorItem|ArmorItem|TieredItem);\n', '', manager, flags=re.M)
    manager = manager.replace('import java.util.List;', 'import java.util.List;\nimport net.minecraft.core.component.DataComponents;')
    manager = manager.replace('item instanceof TieredItem', 'stack.has(DataComponents.TOOL)')
    manager = manager.replace('item instanceof ArmorItem || item instanceof AnimalArmorItem', 'stack.has(DataComponents.EQUIPPABLE)')
    for method in ('Weight', 'Size'):
        manager = manager.replace(f'Helpers.translateEnum(size.get{method}(stack))',
                                  f'Component.translatable("tfc.enum.{method.lower()}." + size.get{method}(stack).name)')
    emit('ItemSizeManager.java', manager)


if __name__ == '__main__':
    port_sizes(*sys.argv[1:])
