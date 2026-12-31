/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.IdentityHashMap;
import java.util.Map;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

final class WoodSawing extends CustomRecipe
{
    private static final WoodSawing INSTANCE = new WoodSawing();
    private static final RecipeSerializer<WoodSawing> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));
    private static final TagKey<Item> SAW = TagKey.create(Registries.ITEM, Identifier.parse("c:tools/saw"));
    // Item components are bound after registration in 26.4.1.
    private record Output(Item item, int count) {}
    private static final Map<Item, Output> RECIPES = new IdentityHashMap<>();

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("sawing"), SERIALIZER);
        Geology.template("sawing").entrySet().forEach(entry -> {
            final var result = entry.getValue().getAsJsonObject();
            RECIPES.put(LFC.item(entry.getKey()), new Output(LFC.item(Identifier.parse(result.get("id").getAsString()).getPath()),
                result.get("count").getAsInt()));
        });
    }

    @Override
    public boolean matches(CraftingInput input, Level level)
    {
        return input.ingredientCount() == 2 && input.items().stream().anyMatch(s -> s.is(SAW))
            && input.items().stream().anyMatch(s -> RECIPES.containsKey(s.getItem()));
    }

    @Override
    public ItemStack assemble(CraftingInput input)
    {
        for (ItemStack stack : input.items())
        {
            final Output result = RECIPES.get(stack.getItem());
            if (result != null) return new ItemStack(result.item, result.count);
        }
        return ItemStack.EMPTY;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input)
    {
        final NonNullList<ItemStack> items = CraftingRecipe.defaultCraftingReminder(input);
        for (int i = 0; i < input.size(); ++i)
        {
            final ItemStack stack = input.getItem(i);
            if (!stack.is(SAW) || stack.nextDamageWillBreak()) continue;
            final ItemStack saw = stack.copyWithCount(1);
            if (saw.isDamageableItem()) saw.setDamageValue(saw.getDamageValue() + 1);
            items.set(i, saw);
        }
        return items;
    }

    @Override public RecipeSerializer<WoodSawing> getSerializer() { return SERIALIZER; }
}
