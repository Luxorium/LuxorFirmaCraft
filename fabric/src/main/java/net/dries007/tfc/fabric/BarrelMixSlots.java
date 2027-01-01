/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

final class BarrelMixSlots
{
    static boolean mix(BarrelData barrel, int slot)
    {
        final ItemStack input = barrel.inventory.getItem(slot);
        if (barrel.tank.amount > BarrelData.capacity() || barrel.tank.isResourceBlank() || input.isEmpty() || (slot == 0 && !barrel.inventory.getItem(1).isEmpty())) return false;
        final class Slot extends SingleStackStorage
        {
            private final int index;
            Slot(int index) { this.index = index; }
            @Override protected ItemStack getStack() { return barrel.inventory.getItem(index); }
            @Override protected void setStack(ItemStack value) { barrel.inventory.getItems().set(index, value); barrel.inventory.setChanged(); }
        }
        final class One extends SingleStackStorage
        {
            ItemStack stack = input.copyWithCount(1);
            @Override protected ItemStack getStack() { return stack; }
            @Override protected void setStack(ItemStack value) { stack = value; }
        }
        final Slot in = new Slot(slot), out = new Slot(1);
        final One single = new One();
        final ItemVariant original = ItemVariant.of(input);
        final ContainerItemContext context = ContainerItemContext.ofSingleSlot(single);
        final var storage = context.find(FluidStorage.ITEM);
        if (storage == null) return false;
        for (var view : storage.nonEmptyViews())
        {
            final FluidVariant added = view.getResource();
            final BarrelRecipes.Recipe recipe = BarrelRecipes.findMix(barrel.tank.variant, barrel.tank.amount, added, view.getAmount());
            if (recipe == null) continue;
            final Fluid result = recipe.resultFluid();
            if (result == null) continue;
            final FluidVariant output = FluidVariant.of(result);
            if (!barrel.canEncode(output)) continue;
            final long multiplier = Math.min(barrel.tank.amount / recipe.inputFluid(), view.getAmount() / recipe.addedAmount());
            if (multiplier <= 0) continue;
            final long target = multiplier * recipe.addedAmount();
            try (Transaction tx = Transaction.openOuter())
            {
                boolean exact = false;
                try (Transaction probe = tx.openNested())
                {
                    if (storage.extract(added, target, probe) == target) { probe.commit(); exact = true; }
                }
                if (!exact && storage.extract(added, Long.MAX_VALUE, tx) < target) continue;
                barrel.tank.updateSnapshots(tx);
                barrel.tank.variant = output;
                barrel.tank.amount = multiplier > BarrelData.capacity() / recipe.outputFluidAmount()
                    ? BarrelData.capacity() : multiplier * recipe.outputFluidAmount();
                if (in.extract(original, 1, tx) != 1) continue;
                if (slot == 0 && !single.stack.isEmpty() && out.insert(ItemVariant.of(single.stack), 1, tx) != 1) continue;
                final ItemStack remainder = slot == 2 ? single.stack.copy() : ItemStack.EMPTY;
                tx.commit();
                if (barrel.getLevel() instanceof net.minecraft.server.level.ServerLevel server) barrel.playRecipeSound(server, recipe, true);
                if (!remainder.isEmpty()) barrel.addMixedResult(remainder);
                return true;
            }
        }
        return false;
    }
    private BarrelMixSlots() {}
}
