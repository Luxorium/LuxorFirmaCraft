/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.world.item.Items;

/** Complements Fabric's normal bucket provider for the non-placeable vanilla milk bucket. */
final class LiquidEmptyMilkStorage implements SingleSlotStorage<FluidVariant>
{
    private final ContainerItemContext context;
    LiquidEmptyMilkStorage(ContainerItemContext context) { this.context = context; }
    @Override public long insert(FluidVariant resource, long amount, TransactionContext tx)
    {
        StoragePreconditions.notBlankNotNegative(resource, amount);
        if (amount < FluidConstants.BUCKET || !resource.equals(FluidVariant.of(Liquids.MILK)) || !context.getItemVariant().isOf(Items.BUCKET)) return 0;
        return context.exchange(ItemVariant.of(Items.MILK_BUCKET, context.getItemVariant().getComponentsPatch()), 1, tx) == 1 ? FluidConstants.BUCKET : 0;
    }
    @Override public long extract(FluidVariant resource, long amount, TransactionContext tx) { StoragePreconditions.notBlankNotNegative(resource, amount); return 0; }
    @Override public boolean isResourceBlank() { return true; }
    @Override public FluidVariant getResource() { return FluidVariant.blank(); }
    @Override public long getAmount() { return 0; }
    @Override public long getCapacity() { return FluidConstants.BUCKET; }
}
