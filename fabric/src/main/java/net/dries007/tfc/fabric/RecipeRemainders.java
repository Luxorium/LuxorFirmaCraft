/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;

final class RecipeRemainders
{
    static NonNullList<ItemStack> defaults(CraftingInput input)
    {
        NonNullList<ItemStack> result = CraftingRecipe.defaultCraftingReminder(input);
        for (int i = 0; i < input.size(); i++)
        {
            ItemStack stack = input.getItem(i);
            if (stack.getItem() instanceof PotteryJug || stack.getItem() instanceof GlassBottle || stack.getItem() instanceof TFCBuckets.Bucket) result.set(i, of(stack));
        }
        return result;
    }
    static ItemStack of(ItemStack input)
    {
        if (input.isEmpty()) return ItemStack.EMPTY;
        if (input.getItem() instanceof PotteryJug || input.getItem() instanceof GlassBottle || input.getItem() instanceof TFCBuckets.Bucket)
        {
            PotteryJug.Content contents = PotteryJug.content(input);
            return !contents.blocked() && contents.amount() > 0 ? new ItemStack(input.getItem()) : ItemStack.EMPTY;
        }
        ItemStackTemplate remainder = input.getItem().getCraftingRemainder();
        return remainder == null ? ItemStack.EMPTY : remainder.create();
    }
}
