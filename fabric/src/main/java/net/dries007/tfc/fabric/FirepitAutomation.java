/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.dries007.tfc.fabric.util.data.Fuel;

/** Side-specific hopper and Fabric transfer access, with transactional stack changes. */
final class FirepitAutomation
{
    static Storage<ItemVariant> forSide(FirepitData pit, Direction side)
    {
        if (side != null && !TFCConfig.SERVER.firePitEnableAutomation.get()) return null;
        if (side == null || !(pit.getLevel() instanceof ServerLevel server) || side == Direction.DOWN) return null;
        List<SingleStackStorage> parts = new ArrayList<>();
        if (side == Direction.UP)
        {
            int end = (pit instanceof FirepitGrillData || pit instanceof FirepitPotData) ? 9 : FirepitData.INPUT + 1;
            for (int i = FirepitData.INPUT; i < end; i++) parts.add(slot(pit, server, i, true, false));
        }
        else if (side.getAxis().isHorizontal())
        {
            parts.add(slot(pit, server, 3, true, false));
            int start = (pit instanceof FirepitGrillData || pit instanceof FirepitPotData) ? FirepitData.INPUT : FirepitData.FIRST_OUTPUT;
            int end = (pit instanceof FirepitGrillData || pit instanceof FirepitPotData) ? 9 : FirepitData.SIZE;
            for (int i = start; i < end; i++) parts.add(slot(pit, server, i, false, true));
        }
        return parts.isEmpty() ? null : new CombinedStorage<>(parts);
    }
    private static SingleStackStorage slot(FirepitData pit, ServerLevel level, int slot, boolean insert, boolean extract)
    {
        return new SingleStackStorage() {
            @Override protected ItemStack getStack() { return pit.inventory.getItem(slot); }
            @Override protected void setStack(ItemStack value) { pit.inventory.setItem(slot, value); }
            @Override protected boolean canInsert(ItemVariant variant)
            {
                if (!insert || pit.reserved(slot)) return false;
                ItemStack item = variant.toStack();
                if (slot == 3) return item.is(Firepit.FUEL) && Fuel.get(item) != null;
                if (pit instanceof FirepitPotData pot) return pot.canInteract() && !pot.locked();
                if (pit instanceof FirepitGrillData) return FirepitGrillData.accepts(level, item);
                return Metals.heat(item) != null || Casting.canFire(item) || Pottery.firing(item) != null
                    || Metals.melt(item) != null || Float.isFinite(Survival.cookingTemperature(item))
                    || level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE, new FirepitHeatingRecipe.Input(item), level).isPresent();
            }
            @Override protected boolean canExtract(ItemVariant variant) { return extract && !pit.reserved(slot) && (!(pit instanceof FirepitPotData pot) || pot.canInteract() && !pot.locked()); }
            @Override protected int getCapacity(ItemVariant variant) { return insert ? 1 : super.getCapacity(variant); }
        };
    }
    private FirepitAutomation() {}
}
