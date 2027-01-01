/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/** Inventory belongs to one matching drop, even if a pack rolls several copies of the block. */
final class ContainerLoot
{
    static void transfer(List<ItemStack> drops, Block block, Supplier<ItemStack> contents)
    {
        for (int i = 0; i < drops.size(); i++)
        {
            final ItemStack drop = drops.get(i);
            if (drop.isEmpty() || !drop.is(block.asItem())) continue;
            final ItemStack container = contents.get();
            container.applyComponents(drop.getComponentsPatch());
            if (drop.getCount() == 1) drops.set(i, container);
            else
            {
                drop.shrink(1);
                drops.add(i, container);
            }
            return;
        }
    }

    private ContainerLoot() {}
}
