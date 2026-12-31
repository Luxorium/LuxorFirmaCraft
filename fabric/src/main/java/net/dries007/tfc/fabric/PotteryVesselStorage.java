/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.Iterator;
import java.util.List;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.server.level.ServerLevel;

final class PotteryVesselStorage implements SlottedStorage<ItemVariant>
{
    private final ContainerItemContext context;
    private final Item item;
    private final List<SingleSlotStorage<ItemVariant>> slots;
    PotteryVesselStorage(ContainerItemContext context, Item item)
    {
        this.context = context; this.item = item;
        this.slots = IntStream.range(0, Casting.SLOTS).mapToObj(Slot::new).map(slot -> (SingleSlotStorage<ItemVariant>) slot).toList();
    }
    private ItemStack stack()
    {
        ItemVariant variant = context.getItemVariant();
        return context.getAmount() == 1 && variant.isOf(item) ? variant.toStack() : ItemStack.EMPTY;
    }
    private boolean editable(ItemStack stack)
    {
        if (stack.isEmpty() || !VesselItem.validContents(stack)) return false;
        final ServerLevel level = PotteryMetalStorage.level();
        if (stack.has(PotteryLegacyComponents.VESSEL) && (level == null || !VesselItem.migrate(stack, level))) return false;
        if (stack.has(Casting.METAL)) return false;
        HeatComponent heat = stack.get(HeatComponent.TYPE);
        return heat == null || (level == null ? heat.lastTemperature() <= 0
            : heat.temperature(stack, CalendarSystem.playerTicks(level)) <= 0);
    }
    private NonNullList<ItemStack> contents(ItemStack stack)
    {
        NonNullList<ItemStack> values = NonNullList.withSize(Casting.SLOTS, ItemStack.EMPTY);
        stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(values);
        return values;
    }
    private boolean exchange(ItemStack stack, List<ItemStack> items, TransactionContext tx)
    {
        if (items.stream().allMatch(ItemStack::isEmpty)) stack.remove(DataComponents.CONTAINER);
        else stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
        return context.exchange(ItemVariant.of(stack), 1, tx) == 1;
    }
    private static boolean food(ItemStack stack) { return stack.has(SurvivalFood.TYPE) || stack.has(DataComponents.FOOD); }
    /** Storage views represent the unpreserved stack that a caller would receive. */
    private static ItemStack visible(ItemStack stack)
    {
        if (stack.isEmpty() || !food(stack)) return stack;
        final ServerLevel level = PotteryMetalStorage.level();
        if (level == null) return ItemStack.EMPTY;
        final ItemStack result = stack.copy();
        Survival.setPreserved(level, result, false);
        return result;
    }
    @Override public int getSlotCount() { return Casting.SLOTS; }
    @Override public SingleSlotStorage<ItemVariant> getSlot(int slot) { return slots.get(slot); }
    @Override public Iterator<StorageView<ItemVariant>> iterator() { return slots.stream().map(slot -> (StorageView<ItemVariant>) slot).iterator(); }
    @Override public long insert(ItemVariant resource, long maxAmount, TransactionContext tx)
    {
        StoragePreconditions.notBlankNotNegative(resource, maxAmount);
        long total = 0;
        for (var slot : slots) { total += slot.insert(resource, maxAmount - total, tx); if (total == maxAmount) break; }
        return total;
    }
    @Override public long extract(ItemVariant resource, long maxAmount, TransactionContext tx)
    {
        StoragePreconditions.notBlankNotNegative(resource, maxAmount);
        long total = 0;
        for (var slot : slots) { total += slot.extract(resource, maxAmount - total, tx); if (total == maxAmount) break; }
        return total;
    }
    private final class Slot implements SingleSlotStorage<ItemVariant>
    {
        final int index;
        Slot(int index) { this.index = index; }
        private ItemStack current()
        {
            ItemStack vessel = stack();
            if (vessel.isEmpty() || !VesselItem.validContents(vessel)) return ItemStack.EMPTY;
            final ServerLevel level = PotteryMetalStorage.level();
            if (vessel.has(PotteryLegacyComponents.VESSEL) && (level == null || !VesselItem.migrate(vessel, level))) return ItemStack.EMPTY;
            return visible(contents(vessel).get(index));
        }
        @Override public boolean isResourceBlank() { return current().isEmpty(); }
        @Override public ItemVariant getResource() { ItemStack current = current(); return current.isEmpty() ? ItemVariant.blank() : ItemVariant.of(current); }
        @Override public long getAmount() { return current().getCount(); }
        @Override public long getCapacity() { ItemStack current = current(); return current.isEmpty() ? Casting.SLOT_LIMIT : Math.min(Casting.SLOT_LIMIT, current.getMaxStackSize()); }
        @Override public long insert(ItemVariant resource, long maxAmount, TransactionContext tx)
        {
            StoragePreconditions.notBlankNotNegative(resource, maxAmount);
            ItemStack vessel = stack(), incoming = resource.toStack();
            if (maxAmount == 0 || !editable(vessel) || !VesselItem.canContainItem(incoming)) return 0;
            if (food(incoming))
            {
                final ServerLevel level = PotteryMetalStorage.level();
                if (level == null) return 0;
                Survival.setPreserved(level, incoming, true);
            }
            NonNullList<ItemStack> contents = contents(vessel);
            ItemStack existing = contents.get(index);
            if (!existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing, incoming)) return 0;
            int amount = (int) Math.min(maxAmount, Math.max(0, Math.min(Casting.SLOT_LIMIT, incoming.getMaxStackSize()) - existing.getCount()));
            if (amount <= 0) return 0;
            contents.set(index, incoming.copyWithCount(existing.getCount() + amount));
            return exchange(vessel, contents, tx) ? amount : 0;
        }
        @Override public long extract(ItemVariant resource, long maxAmount, TransactionContext tx)
        {
            StoragePreconditions.notBlankNotNegative(resource, maxAmount);
            ItemStack vessel = stack();
            if (maxAmount == 0 || !editable(vessel)) return 0;
            NonNullList<ItemStack> contents = contents(vessel);
            ItemStack existing = contents.get(index);
            if (existing.isEmpty() || !resource.matches(visible(existing))) return 0;
            int amount = (int) Math.min(maxAmount, existing.getCount());
            existing.shrink(amount);
            if (existing.isEmpty()) contents.set(index, ItemStack.EMPTY);
            return exchange(vessel, contents, tx) ? amount : 0;
        }
    }
}
