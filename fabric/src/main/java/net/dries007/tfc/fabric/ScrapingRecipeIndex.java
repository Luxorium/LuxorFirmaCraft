/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Candidate items are a conservative superset; full component checks run at lookup. */
final class ScrapingRecipeIndex
{
    private final Map<Item, List<ScrapingRecipe>> byItem;

    ScrapingRecipeIndex(Collection<ScrapingRecipe> recipes)
    {
        final Map<Item, List<ScrapingRecipe>> result = new HashMap<>();
        for (ScrapingRecipe recipe : recipes)
        {
            for (Item item : candidates(recipe.ingredient()))
                result.computeIfAbsent(item, ignored -> new ArrayList<>()).add(recipe);
        }
        byItem = result;
    }

    ScrapingRecipe find(ItemStack input, ServerLevel level)
    {
        if (input.isEmpty()) return null;
        final var context = new ScrapingRecipe.Input(input, level);
        for (ScrapingRecipe recipe : byItem.getOrDefault(input.getItem(), List.of()))
            if (recipe.matches(context, level)) return recipe;
        return null;
    }

    private static Collection<Item> candidates(JsonElement input)
    {
        if (input.isJsonArray())
        {
            final Set<Item> result = new HashSet<>();
            for (JsonElement child : input.getAsJsonArray()) result.addAll(candidates(child));
            return result;
        }
        if (input.isJsonPrimitive()) return named(input.getAsString());
        final JsonObject object = input.getAsJsonObject();
        if (object.has("item")) return named(object.get("item").getAsString());
        if (object.has("tag")) return named("#" + object.get("tag").getAsString());
        final String type = object.get("type").getAsString();
        if (type.equals("tfc:and"))
        {
            Set<Item> intersection = null;
            for (JsonElement child : object.getAsJsonArray("children"))
            {
                Collection<Item> childItems = candidates(child);
                if (intersection == null) intersection = new HashSet<>(childItems);
                else intersection.retainAll(childItems);
            }
            return intersection == null ? Set.of() : intersection;
        }
        if (type.equals("tfc:or") || type.equals("neoforge:compound")) return candidates(object.get("children"));
        return BuiltInRegistries.ITEM.stream().toList();
    }

    private static Collection<Item> named(String value)
    {
        if (value.startsWith("#"))
        {
            final TagKey<Item> key = TagKey.create(Registries.ITEM, Identifier.parse(value.substring(1)));
            return BuiltInRegistries.ITEM.get(key).map(tag -> tag.stream().map(holder -> holder.value()).toList()).orElse(List.of());
        }
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(value)).map(List::of).orElse(List.of());
    }
}
