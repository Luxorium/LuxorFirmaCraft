/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.dries007.tfc.fabric.common.component.food.FoodData;

/** Upstream meal ingredients and dynamic food modifier. */
public final class RecipeMeal
{
    private record Ingredients(List<ItemStack> contents)
    {
        static final Codec<Ingredients> CODEC = ItemStack.OPTIONAL_CODEC.listOf().xmap(Ingredients::new, Ingredients::contents);
        static final StreamCodec<RegistryFriendlyByteBuf, Ingredients> STREAM = ItemStack.OPTIONAL_STREAM_CODEC
            .apply(ByteBufCodecs.list()).map(Ingredients::new, Ingredients::contents);
        Ingredients { contents = contents.stream().map(ItemStack::copy).toList(); }
        @Override public boolean equals(Object other)
        {
            if (!(other instanceof Ingredients that) || contents.size() != that.contents.size()) return false;
            for (int i = 0; i < contents.size(); i++) if (!ItemStack.matches(contents.get(i), that.contents.get(i))) return false;
            return true;
        }
        @Override public int hashCode() { return ItemStack.hashStackList(contents); }
    }
    private static final DataComponentType<Ingredients> INGREDIENTS = DataComponentType.<Ingredients>builder()
        .persistent(Ingredients.CODEC).networkSynchronized(Ingredients.STREAM).build();

    static void register() { Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("ingredients"), INGREDIENTS); }

    public static List<ItemStack> ingredients(ItemStack stack)
    {
        Ingredients component = stack.get(INGREDIENTS);
        return component == null ? List.of() : component.contents().stream().map(ItemStack::copy).toList();
    }

    public static void setIngredients(ItemStack stack, List<ItemStack> ingredients)
    {
        stack.set(INGREDIENTS, new Ingredients(ingredients));
    }

    static boolean supports(JsonObject modifier)
    {
        try
        {
            if (!Set.of("type", "food", "portions").containsAll(modifier.keySet()) || !modifier.has("food") || !modifier.has("portions")
                || !modifier.get("food").isJsonObject() || !modifier.get("portions").isJsonArray()
                || FoodData.CODEC.parse(JsonOps.INSTANCE, modifier.get("food")).result().isEmpty()) return false;
            for (JsonElement element : modifier.getAsJsonArray("portions"))
            {
                if (!element.isJsonObject()) return false;
                JsonObject portion = element.getAsJsonObject();
                if (!Set.of("ingredient", "nutrient_modifier", "water_modifier", "saturation_modifier").containsAll(portion.keySet())) return false;
                if (portion.has("ingredient") && !RecipeIngredient.supports(portion.get("ingredient"))) return false;
                for (String name : List.of("nutrient_modifier", "water_modifier", "saturation_modifier"))
                    if (portion.has(name) && (!portion.get(name).isJsonPrimitive() || !portion.getAsJsonPrimitive(name).isNumber() || !Float.isFinite(portion.get(name).getAsFloat()))) return false;
            }
            return true;
        }
        catch (RuntimeException ex) { return false; }
    }

    static ItemStack apply(ItemStack output, List<ItemStack> inputs, ServerLevel level, JsonObject modifier)
    {
        if (level == null || !supports(modifier) || output.get(SurvivalFood.TYPE) == null) return output;
        final ArrayList<ItemStack> grouped = new ArrayList<>();
        for (ItemStack input : inputs)
        {
            if (input.isEmpty() || SurvivalFood.profile(input) == null) continue;
            ItemStack existing = null;
            for (ItemStack entry : grouped) if (entry.getItem() == input.getItem()) { existing = entry; break; }
            if (existing != null) existing.grow(1);
            else
            {
                ItemStack copy = input.copyWithCount(1);
                SurvivalFood component = copy.getOrDefault(SurvivalFood.TYPE, SurvivalFood.UNDATED);
                copy.set(SurvivalFood.TYPE, component.withDate(-3, component.sealedAt()));
                HeatComponent.setTemperature(copy, level, 0);
                grouped.add(copy);
            }
        }
        if (grouped.isEmpty()) return output;
        grouped.sort(Comparator.comparingInt(ItemStack::getCount).thenComparing(stack -> BuiltInRegistries.ITEM.getKey(stack.getItem())));
        FoodData base = FoodData.CODEC.parse(JsonOps.INSTANCE, modifier.get("food")).result().orElseThrow();
        float[] nutrition = base.nutrients().clone();
        float water = base.water(), saturation = base.saturation();
        for (ItemStack ingredient : grouped)
        {
            for (JsonElement element : modifier.getAsJsonArray("portions"))
            {
                JsonObject portion = element.getAsJsonObject();
                if (portion.has("ingredient") && !RecipeIngredient.matches(portion.get("ingredient"), ingredient, level)) continue;
                SurvivalFood.Profile profile = SurvivalFood.profile(ingredient);
                if (profile != null)
                {
                    float nutrient = portion.has("nutrient_modifier") ? portion.get("nutrient_modifier").getAsFloat() : 1f;
                    float w = portion.has("water_modifier") ? portion.get("water_modifier").getAsFloat() : 1f;
                    float s = portion.has("saturation_modifier") ? portion.get("saturation_modifier").getAsFloat() : 1f;
                    for (int i = 0; i < nutrition.length; i++) nutrition[i] += profile.nutrients()[i] * nutrient * ingredient.getCount();
                    water += profile.water() * w * ingredient.getCount();
                    saturation += profile.saturation() * s * ingredient.getCount();
                }
                break;
            }
        }
        output.set(INGREDIENTS, new Ingredients(grouped));
        SurvivalFood previous = output.get(SurvivalFood.TYPE);
        FoodData meal = new FoodData(base.hunger(), water, saturation, 0, nutrition, base.decayModifier());
        output.set(SurvivalFood.TYPE, new SurvivalFood(SurvivalFood.rounded(CalendarSystem.playerTicks(level)), previous.sealedAt(), previous.traits(), Optional.of(meal)));
        return output;
    }
}
