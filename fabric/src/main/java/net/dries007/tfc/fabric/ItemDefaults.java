/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;

/**
 * Once the data is loaded, every item that stacks gets the stack limit of its TFC weight, and vanilla food without a
 * TFC definition stops being food. Stacks saved with a higher count keep it, but cannot grow.
 */
public final class ItemDefaults
{
    public static void apply()
    {
        for (Item item : BuiltInRegistries.ITEM)
        {
            final var holder = item.builtInRegistryHolder();
            if (!holder.areComponentsBound()) continue;
            final DataComponentMap current = holder.components();
            final ItemStack stack = new ItemStack(item);
            if (stack.isEmpty()) continue;
            final int previous = current.getOrDefault(DataComponents.MAX_STACK_SIZE, 1);
            final int limit = previous == 1 ? 1 : ItemSizeManager.get(stack).getWeight(stack).stackSize;
            final boolean notFood = current.has(DataComponents.FOOD) && !SurvivalFood.PROFILES.containsKey(item);
            if (previous == limit && !notFood) continue;

            final DataComponentMap.Builder builder = DataComponentMap.builder().addAll(current).set(DataComponents.MAX_STACK_SIZE, limit);
            if (notFood)
            {
                builder.set(DataComponents.FOOD, null);
                if (item != Items.HONEY_BOTTLE) builder.set(DataComponents.CONSUMABLE, null);
            }
            holder.bindComponents(builder.build());
        }
    }

    private ItemDefaults() {}
}
