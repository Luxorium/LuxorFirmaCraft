/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;

/** Client-side example stacks for recipe viewers. Nothing here decides whether a recipe matches. */
final class JeiStacks
{
    static final long PER_MB = FluidConstants.BUCKET / 1000;
    private static final TagKey<Item> FLUID_CONTAINERS = TagKey.create(Registries.ITEM, LFC.id("fluid_item_ingredient_empty_containers"));

    static ItemStack stack(String path)
    {
        return BuiltInRegistries.ITEM.getOptional(LFC.id(path)).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    static List<ItemStack> tag(String id)
    {
        return tag(TagKey.create(Registries.ITEM, Identifier.parse(id)));
    }

    private static List<ItemStack> tag(TagKey<Item> tag)
    {
        return BuiltInRegistries.ITEM.get(tag).stream().flatMap(set -> set.stream()).map(holder -> fresh(new ItemStack(holder.value()))).toList();
    }

    static List<ItemStack> items(Ingredient ingredient)
    {
        return ingredient.items().map(holder -> fresh(new ItemStack(holder.value()))).toList();
    }

    /** Food in a recipe viewer has no age, as in the upstream transient display stacks. */
    static ItemStack fresh(ItemStack stack)
    {
        final SurvivalFood food = stack.get(SurvivalFood.TYPE);
        if (food != null) stack.set(SurvivalFood.TYPE, food.withDate(-2, -1));
        return stack;
    }

    static List<ItemStack> items(JsonElement value)
    {
        final List<ItemStack> result = resolve(value);
        final int count = count(value);
        return result == null ? List.of() : count == 1 ? result : result.stream().map(stack -> stack.copyWithCount(count)).toList();
    }

    /** Heating recipes keep compact ids next to embedded JSON. */
    static List<ItemStack> heatingItems(List<String> ingredients)
    {
        final List<ItemStack> result = new ArrayList<>();
        for (String ingredient : ingredients)
            result.addAll(items(ingredient.startsWith("@json:") ? JsonParser.parseString(ingredient.substring(6)) : new com.google.gson.JsonPrimitive(ingredient)));
        return List.copyOf(result);
    }

    static int count(JsonElement value)
    {
        return value.isJsonObject() && value.getAsJsonObject().has("count") ? Math.max(1, value.getAsJsonObject().get("count").getAsInt()) : 1;
    }

    /** @return the matching items, or null if this predicate accepts any item. */
    private static List<ItemStack> resolve(JsonElement value)
    {
        if (value.isJsonArray())
        {
            final List<ItemStack> all = new ArrayList<>();
            for (JsonElement child : value.getAsJsonArray())
            {
                final List<ItemStack> options = resolve(child);
                if (options != null) all.addAll(options);
            }
            return all;
        }
        if (value.isJsonPrimitive())
        {
            final String id = value.getAsString();
            if (id.startsWith("#")) return tag(id.substring(1));
            return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).map(item -> List.of(fresh(new ItemStack(item)))).orElse(List.of());
        }
        final JsonObject object = value.getAsJsonObject();
        if (object.has("item")) return resolve(object.get("item"));
        if (object.has("tag")) return tag(object.get("tag").getAsString());
        return switch (object.get("type").getAsString())
        {
            case "tfc:or", "neoforge:compound" -> resolve(object.get("children"));
            case "tfc:and" -> {
                List<ItemStack> all = null;
                for (JsonElement child : object.getAsJsonArray("children"))
                {
                    if (!selects(child)) continue;
                    final List<ItemStack> options = resolve(child);
                    if (options == null) continue;
                    all = all == null ? options : all.stream().filter(stack -> options.stream().anyMatch(other -> other.is(stack.getItem()))).toList();
                }
                yield all == null ? null : constrain(object, all);
            }
            case "tfc:fluid_content" -> constrain(object, tag(FLUID_CONTAINERS));
            default -> null;
        };
    }

    private static boolean selects(JsonElement value)
    {
        return !value.isJsonObject() || !value.getAsJsonObject().has("type")
            || Set.of("tfc:and", "tfc:or", "neoforge:compound").contains(value.getAsJsonObject().get("type").getAsString());
    }

    /** Shows the state that an ingredient needs, such as a trait, heat or stored fluid. */
    static List<ItemStack> constrain(JsonElement value, List<ItemStack> stacks)
    {
        if (!value.isJsonObject() || !value.getAsJsonObject().has("type")) return stacks;
        final JsonObject object = value.getAsJsonObject();
        switch (object.get("type").getAsString())
        {
            case "tfc:and" -> {
                for (JsonElement child : object.getAsJsonArray("children")) stacks = constrain(child, stacks);
                return stacks;
            }
            case "tfc:has_trait" -> {
                final Identifier trait = Identifier.parse(object.get("trait").getAsString());
                return stacks.stream().map(stack -> trait(stack.copy(), trait, true)).toList();
            }
            case "tfc:heat" -> {
                return object.has("min") ? stacks.stream().map(stack -> heat(stack.copy(), object.get("min").getAsFloat())).toList() : stacks;
            }
            case "tfc:fluid_content" -> {
                final JsonObject fluid = object.getAsJsonObject("fluid");
                final List<ItemStack> filled = new ArrayList<>();
                for (Fluid option : fluids(fluid.get("fluid").getAsString()))
                    for (ItemStack stack : stacks)
                    {
                        final ItemStack result = fill(stack, option, fluid.get("amount").getAsLong() * PER_MB);
                        if (!result.isEmpty()) filled.add(result);
                    }
                return List.copyOf(filled);
            }
            default -> { return stacks; }
        }
    }

    private static ItemStack trait(ItemStack stack, Identifier trait, boolean apply)
    {
        final SurvivalFood food = stack.get(SurvivalFood.TYPE);
        if (food == null || food.traits().contains(trait) == apply) return stack;
        final List<Identifier> traits = new ArrayList<>(food.traits());
        if (apply) traits.add(trait); else traits.remove(trait);
        stack.set(SurvivalFood.TYPE, new SurvivalFood(food.creationDate(), food.sealedAt(), traits, food.food(), food.sealedModifier()));
        return stack;
    }

    static ItemStack heat(ItemStack stack, float temperature)
    {
        final var level = Minecraft.getInstance().level;
        if (level != null) HeatComponent.setTemperature(stack, level, temperature);
        return stack;
    }

    /** Fills one container, or returns an empty stack if it cannot hold the amount. */
    static ItemStack fill(ItemStack stack, Fluid fluid, long droplets)
    {
        final ItemStack[] held = {stack.copyWithCount(1)};
        final var slot = new SingleStackStorage() {
            @Override protected ItemStack getStack() { return held[0]; }
            @Override protected void setStack(ItemStack value) { held[0] = value; }
        };
        final var storage = ContainerItemContext.ofSingleSlot(slot).find(FluidStorage.ITEM);
        if (storage == null || ItemVariant.of(held[0]).isBlank()) return ItemStack.EMPTY;
        try (Transaction transaction = Transaction.openOuter())
        {
            if (storage.insert(FluidVariant.of(fluid), Math.max(droplets, FluidConstants.BUCKET), transaction) < droplets) return ItemStack.EMPTY;
            transaction.commit();
        }
        return held[0];
    }

    static List<Fluid> fluids(String name)
    {
        final Set<Fluid> result = new LinkedHashSet<>();
        if (name.startsWith("#"))
            BuiltInRegistries.FLUID.get(TagKey.create(Registries.FLUID, Identifier.parse(name.substring(1)))).ifPresent(set -> set.forEach(holder -> {
                if (holder.value().isSource(holder.value().defaultFluidState())) result.add(holder.value());
            }));
        else BuiltInRegistries.FLUID.getOptional(Identifier.parse(name)).ifPresent(result::add);
        return List.copyOf(result);
    }

    static List<Fluid> fluids(JsonElement value)
    {
        final JsonObject object = value.getAsJsonObject();
        return fluids(object.has("tag") ? "#" + object.get("tag").getAsString() : object.get("fluid").getAsString());
    }

    static List<ItemStack> outputs(RecipeOutput output, List<ItemStack> inputs)
    {
        final List<ItemStack> result = (inputs.isEmpty() ? List.of(ItemStack.EMPTY) : inputs).stream().map(input -> output(output, input)).toList();
        return result.stream().allMatch(ItemStack::isEmpty) ? List.of() : result;
    }

    /** Applies only the parts of an output that are visible before crafting. */
    static ItemStack output(RecipeOutput output, ItemStack input)
    {
        ItemStack result = output.preview();
        for (RecipeOutput.Modifier modifier : output.modifiers())
        {
            switch (modifier.type())
            {
                case "tfc:copy_input", "tfc:damage_crafting_remainder" -> result = input.copyWithCount(1);
                case "tfc:crafting_remainder" -> result = RecipeRemainders.of(input);
                case "tfc:empty_bowl" -> result = RecipeBowl.get(input);
                case "tfc:remove_dye" -> { result = input.copyWithCount(1); result.remove(DataComponents.DYED_COLOR); }
                case "tfc:dye_leather" -> result = DyedItemColor.applyDyes(result, List.of(modifier.color().orElseThrow()));
                case "tfc:add_glass" -> {
                    if (!result.isEmpty() && !input.isEmpty())
                    {
                        var existing = result.getOrDefault(GlassOperations.TYPE, GlassOperations.EMPTY);
                        result.set(GlassOperations.TYPE, new GlassOperations(existing.steps(), input.copyWithCount(1)));
                    }
                }
                case "tfc:flower_cutting" -> result = input.isEmpty() ? ItemStack.EMPTY : FlowerCutting.grow(input.copyWithCount(1));
                case "tfc:add_trait" -> result = trait(result.copy(), modifier.trait().orElseThrow(), true);
                case "tfc:remove_trait" -> result = trait(result.copy(), modifier.trait().orElseThrow(), false);
                default -> { }
            }
        }
        return fresh(result);
    }

    private JeiStacks() {}
}
