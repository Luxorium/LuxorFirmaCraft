/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;

final class BarrelItemStorage
{
    static Storage<ItemVariant> forSide(BarrelData barrel, Direction side)
    {
        if (side != null && !TFCConfig.SERVER.barrelEnableAutomation.get()) return null;
        final Direction facing = barrel.getBlockState().getValue(Barrel.FACING);
        final boolean inputItem = side == null || side == facing;
        final boolean outputItem = side == null || side == facing.getOpposite();
        final boolean containerSide = side == null || (facing == Direction.UP ? side.getAxis().isHorizontal()
            : side.getAxis().isHorizontal() && side.getAxis() != facing.getAxis());
        final List<SingleStackStorage> parts = new ArrayList<>();
        for (int i = 0; i < 3; i++)
        {
            final int slot = i;
            final boolean insert = side == null || (slot == 0 && containerSide) || (slot == 2 && inputItem);
            final boolean extract = side == null || (slot == 1 && containerSide) || (slot == 2 && outputItem);
            parts.add(new SingleStackStorage() {
                @Override protected ItemStack getStack() { return barrel.inventory.getItem(slot); }
                @Override protected void setStack(ItemStack value) { barrel.inventory.getItems().set(slot, value); barrel.inventory.setChanged(); }
                @Override protected boolean canInsert(ItemVariant variant) { return insert && !barrel.sealed() && barrel.canInteract() && barrel.validItem(slot, variant.toStack()); }
                @Override protected boolean canExtract(ItemVariant variant) { return extract && !barrel.sealed() && barrel.canInteract(); }
            });
        }
        return new CombinedStorage<>(parts);
    }
    private BarrelItemStorage() {}
}
