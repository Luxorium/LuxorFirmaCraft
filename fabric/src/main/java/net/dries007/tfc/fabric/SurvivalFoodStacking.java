/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.world.item.ItemStack;

final class SurvivalFoodStacking
{
    static boolean compatible(ItemStack left, ItemStack right)
    {
        if (left.isEmpty() || right.isEmpty()) return false;
        final SurvivalFood a = left.get(SurvivalFood.TYPE), b = right.get(SurvivalFood.TYPE);
        if (a == null || b == null) return false;
        if ((a.creationDate() < 0 || b.creationDate() < 0) && a.creationDate() != b.creationDate()) return false;
        final ItemStack leftCopy = left.copyWithCount(1), rightCopy = right.copyWithCount(1);
        leftCopy.set(SurvivalFood.TYPE, a.withDate(0, a.sealedAt()));
        rightCopy.set(SurvivalFood.TYPE, b.withDate(0, b.sealedAt()));
        return ItemStack.isSameItemSameComponents(leftCopy, rightCopy);
    }
}
