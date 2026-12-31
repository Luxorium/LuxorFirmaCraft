/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

final class JugFluidStorage implements SingleSlotStorage<FluidVariant>
{
    private final ContainerItemContext context;
    private final Item item;

    JugFluidStorage(ContainerItemContext context, Item item)
    {
        this.context = context;
        this.item = item;
    }

    private ItemStack stack()
    {
        final ItemVariant variant = context.getItemVariant();
        return variant.isOf(item) ? variant.toStack() : ItemStack.EMPTY;
    }

    private long capacity() { return item instanceof GlassBottle bottle ? bottle.capacity() : PotteryJug.capacity(); }

    private boolean update(ItemStack stack, FluidVariant fluid, long amount)
    {
        return item instanceof GlassBottle bottle ? bottle.setContent(stack, fluid, amount) : PotteryJug.setContent(stack, fluid, amount);
    }

    @Override
    public long insert(FluidVariant resource, long maxAmount, TransactionContext transaction)
    {
        StoragePreconditions.notBlankNotNegative(resource, maxAmount);
        final ItemStack stack = stack();
        if (stack.isEmpty() || maxAmount == 0 || !PotteryJug.canContain(resource)) return 0;
        final PotteryJug.Content current = PotteryJug.content(stack);
        if (current.blocked() || (!current.variant().isBlank() && !current.variant().equals(resource))) return 0;
        final long amount = Math.min(maxAmount, Math.max(0, capacity() - current.amount()));
        if (amount == 0 || !update(stack, resource, current.amount() + amount)) return 0;
        return context.exchange(ItemVariant.of(stack), 1, transaction) == 1 ? amount : 0;
    }

    @Override
    public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction)
    {
        StoragePreconditions.notBlankNotNegative(resource, maxAmount);
        final ItemStack stack = stack();
        if (stack.isEmpty() || maxAmount == 0) return 0;
        final PotteryJug.Content current = PotteryJug.content(stack);
        if (current.blocked() || !current.variant().equals(resource)) return 0;
        final long amount = Math.min(maxAmount, current.amount());
        if (amount == 0 || !update(stack, resource, current.amount() - amount)) return 0;
        return context.exchange(ItemVariant.of(stack), 1, transaction) == 1 ? amount : 0;
    }

    @Override public boolean isResourceBlank() { return getResource().isBlank(); }
    @Override public FluidVariant getResource() { return PotteryJug.content(stack()).variant(); }
    @Override public long getAmount() { return PotteryJug.content(stack()).amount(); }
    @Override public long getCapacity() { return Math.max(capacity(), getAmount()); }
}
