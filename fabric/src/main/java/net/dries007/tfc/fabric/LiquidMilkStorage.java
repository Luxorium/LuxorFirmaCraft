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

/** Vanilla milk buckets exchange atomically as a whole bucket, like other bucket items. */
final class LiquidMilkStorage implements SingleSlotStorage<FluidVariant>
{
    private final ContainerItemContext context;
    LiquidMilkStorage(ContainerItemContext context) { this.context = context; }
    @Override public long insert(FluidVariant resource, long maxAmount, TransactionContext tx) { StoragePreconditions.notBlankNotNegative(resource, maxAmount); return 0; }
    @Override public long extract(FluidVariant resource, long maxAmount, TransactionContext tx)
    {
        StoragePreconditions.notBlankNotNegative(resource, maxAmount);
        if (maxAmount < FluidConstants.BUCKET || !context.getItemVariant().isOf(Items.MILK_BUCKET) || !resource.equals(FluidVariant.of(Liquids.MILK))) return 0;
        return context.exchange(ItemVariant.of(Items.BUCKET, context.getItemVariant().getComponentsPatch()), 1, tx) == 1 ? FluidConstants.BUCKET : 0;
    }
    @Override public boolean isResourceBlank() { return !context.getItemVariant().isOf(Items.MILK_BUCKET); }
    @Override public FluidVariant getResource() { return isResourceBlank() ? FluidVariant.blank() : FluidVariant.of(Liquids.MILK); }
    @Override public long getAmount() { return isResourceBlank() ? 0 : FluidConstants.BUCKET; }
    @Override public long getCapacity() { return FluidConstants.BUCKET; }
}
