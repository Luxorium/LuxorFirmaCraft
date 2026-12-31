/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** Combine food with identical components apart from its creation date. */
final class FoodCombiningRecipe extends CustomRecipe
{
    static final FoodCombiningRecipe INSTANCE = new FoodCombiningRecipe();
    private static final RecipeSerializer<FoodCombiningRecipe> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));
    static void register() { Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("food_combining"), SERIALIZER); }

    private static boolean equivalent(ItemStack first, ItemStack second)
    {
        SurvivalFood a = first.get(SurvivalFood.TYPE), b = second.get(SurvivalFood.TYPE);
        if (a == null || b == null) return false;
        ItemStack left = first.copyWithCount(1), right = second.copyWithCount(1);
        left.set(SurvivalFood.TYPE, a.withDate(0, a.sealedAt()));
        right.set(SurvivalFood.TYPE, b.withDate(0, b.sealedAt()));
        return ItemStack.isSameItemSameComponents(left, right);
    }
    @Override public boolean matches(CraftingInput input, Level level)
    {
        ItemStack first = ItemStack.EMPTY;
        int count = 0;
        for (ItemStack stack : input.items())
        {
            if (stack.isEmpty()) continue;
            if (!stack.has(SurvivalFood.TYPE)) return false;
            if (first.isEmpty()) first = stack;
            else if (!equivalent(first, stack)) return false;
            count++;
        }
        return count > 1;
    }
    @Override public ItemStack assemble(CraftingInput input)
    {
        ItemStack result = ItemStack.EMPTY;
        int count = 0;
        long oldest = -1;
        for (ItemStack stack : input.items())
        {
            SurvivalFood food = stack.get(SurvivalFood.TYPE);
            if (stack.isEmpty() || food == null) continue;
            count++;
            if (oldest == -1 || oldest > food.creationDate()) oldest = food.creationDate();
            if (result.isEmpty()) result = stack.copy();
        }
        if (result.isEmpty()) return result;
        result.setCount(count);
        SurvivalFood food = result.get(SurvivalFood.TYPE);
        result.set(SurvivalFood.TYPE, food.withDate(oldest, food.sealedAt()));
        return result;
    }
    @Override public NonNullList<ItemStack> getRemainingItems(CraftingInput input)
    {
        return NonNullList.withSize(input.size(), ItemStack.EMPTY);
    }
    @Override public RecipeSerializer<FoodCombiningRecipe> getSerializer() { return SERIALIZER; }
}
