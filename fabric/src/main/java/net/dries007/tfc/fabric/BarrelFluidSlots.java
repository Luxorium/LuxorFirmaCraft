/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.world.item.ItemStack;

final class BarrelFluidSlots
{
    static void transfer(BarrelData barrel)
    {
        ItemStack input = barrel.inventory.getItem(0);
        if (input.isEmpty() || !barrel.inventory.getItem(1).isEmpty()) return;
        final class Slot extends SingleStackStorage
        {
            private final int slot;
            Slot(int slot) { this.slot = slot; }
            @Override protected ItemStack getStack() { return barrel.inventory.getItem(slot); }
            @Override protected void setStack(ItemStack value) { barrel.inventory.getItems().set(slot, value); barrel.inventory.setChanged(); }
        }
        // A single-slot context has nowhere to put the transformed item when the input
        // is stacked. Work on one temporary item, then move the result atomically.
        final class One extends SingleStackStorage
        {
            ItemStack stack = input.copyWithCount(1);
            @Override protected ItemStack getStack() { return stack; }
            @Override protected void setStack(ItemStack value) { stack = value; }
        }
        final Slot in = new Slot(0), out = new Slot(1);
        final One single = new One();
        final ItemVariant original = ItemVariant.of(input);
        final ContainerItemContext context = ContainerItemContext.ofSingleSlot(single);
        final var fluid = context.find(FluidStorage.ITEM);
        if (fluid == null) return;
        try (Transaction tx = Transaction.openOuter())
        {
            long moved = StorageUtil.move(fluid, barrel.tank, ignored -> true, Long.MAX_VALUE, tx);
            if (moved == 0)
            {
                // Discrete containers such as buckets cannot drain a fraction. TFC
                // empties the whole bucket and discards what the barrel cannot hold.
                for (var view : fluid.nonEmptyViews())
                {
                    try (Transaction nested = tx.openNested())
                    {
                        var resource = view.getResource();
                        long drained = fluid.extract(resource, Long.MAX_VALUE, nested);
                        long inserted = drained == 0 ? 0 : barrel.tank.insert(resource, drained, nested);
                        if (inserted > 0) { nested.commit(); moved = inserted; break; }
                    }
                }
            }
            if (moved == 0) moved = StorageUtil.move(barrel.tank, fluid, ignored -> true, Long.MAX_VALUE, tx);
            if (moved == 0 || in.extract(original, 1, tx) != 1) return;
            if (!single.stack.isEmpty() && out.insert(ItemVariant.of(single.stack), 1, tx) != 1) return;
            tx.commit();
        }
    }
    private BarrelFluidSlots() {}
}
