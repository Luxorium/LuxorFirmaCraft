/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumables;

import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;

/**
 * Once the data is loaded, every item that stacks gets the stack limit of its TFC weight, and vanilla food without a
 * TFC definition stops being food. Stacks saved with a higher count keep it, but cannot grow.
 */
public final class ItemDefaults
{
    // A pack can change which items are edible between reloads. Keep the registration defaults.
    private static final Map<Item, DataComponentMap> ORIGINAL = new IdentityHashMap<>();

    public static synchronized void apply()
    {
        for (Item item : BuiltInRegistries.ITEM)
        {
            final var holder = item.builtInRegistryHolder();
            if (!holder.areComponentsBound()) continue;
            final DataComponentMap current = holder.components();
            final ItemStack stack = new ItemStack(item);
            if (stack.isEmpty()) continue;
            final DataComponentMap original = ORIGINAL.computeIfAbsent(item, ignored -> current);
            final int previous = original.getOrDefault(DataComponents.MAX_STACK_SIZE, 1);
            final int limit = previous == 1 ? 1 : ItemSizeManager.get(stack).getWeight(stack).stackSize;
            final var definition = SurvivalFood.definition(stack);
            final boolean edible = definition != null ? definition.edible()
                : original.has(DataComponents.FOOD) && SurvivalFood.PROFILES.containsKey(item);
            final var consumable = edible ? Consumables.DEFAULT_FOOD
                : original.has(DataComponents.FOOD) && item != Items.HONEY_BOTTLE ? null : original.get(DataComponents.CONSUMABLE);
            final var food = definition == null ? original.get(SurvivalFood.TYPE) : SurvivalFood.UNDATED;
            if (current.getOrDefault(DataComponents.MAX_STACK_SIZE, 1) == limit
                && current.get(DataComponents.FOOD) == (edible ? SurvivalFood.EDIBLE : null)
                && current.get(DataComponents.CONSUMABLE) == consumable && current.get(SurvivalFood.TYPE) == food) continue;

            holder.bindComponents(DataComponentMap.builder().addAll(current)
                .set(DataComponents.MAX_STACK_SIZE, limit)
                .set(DataComponents.FOOD, edible ? SurvivalFood.EDIBLE : null)
                .set(DataComponents.CONSUMABLE, consumable)
                .set(SurvivalFood.TYPE, food).build());
        }
    }

    private ItemDefaults() {}
}
