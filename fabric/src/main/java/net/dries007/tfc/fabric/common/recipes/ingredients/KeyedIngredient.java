/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.common.recipes.ingredients;

import java.util.Collection;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.dries007.tfc.fabric.common.recipes.RecipeHelpers;
import net.dries007.tfc.fabric.util.collections.IndirectHashCollection;

public interface KeyedIngredient extends Predicate<ItemStack>
{
    Collection<Item> keys();

    static KeyedIngredient of(Ingredient ingredient)
    {
        return of(ingredient, () -> RecipeHelpers.itemKeys(ingredient));
    }

    static <R> KeyedIngredient ofMatchingAnyRecipeInput(IndirectHashCollection<Item, R> cache,
        Supplier<? extends Collection<R>> recipes, Function<R, Ingredient> ingredient)
    {
        return of(stack -> !cache.getAll(stack.getItem()).isEmpty(), () -> recipes.get().stream()
            .flatMap(recipe -> RecipeHelpers.stream(ingredient.apply(recipe))).toList());
    }

    static KeyedIngredient of(Predicate<ItemStack> predicate, Supplier<Collection<Item>> keys)
    {
        return new KeyedIngredient()
        {
            @Override public Collection<Item> keys() { return keys.get(); }
            @Override public boolean test(ItemStack stack) { return predicate.test(stack); }
        };
    }
}
