/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DynamicOps;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Reloadable original TFC pot recipes; ingredients retain all their predicates. */
final class FirepitPotRecipes
{
    private static volatile long epoch;
    private static volatile List<Recipe> recipes = List.of();
    static void register()
    {
        PotOutput.bootstrap();
        PotMachineRecipe.register();
        ServerLifecycleEvents.SERVER_STARTING.register(FirepitPotRecipes::refresh);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> { if (success) refresh(server); });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { recipes = List.of(); epoch++; });
    }
    private static void refresh(net.minecraft.server.MinecraftServer server)
    {
        recipes = server.getRecipeManager().getRecipes().stream()
            .filter(holder -> holder.value() instanceof PotMachineRecipe)
            .map(holder -> ((PotMachineRecipe) holder.value()).value().withId(holder.id().identifier()))
            .sorted(java.util.Comparator.comparing(Recipe::fallback).thenComparing(Recipe::id)).toList();
        epoch++;
    }
    static long epoch() { return epoch; }
    static Recipe parse(Identifier id, JsonObject json, DynamicOps<JsonElement> ops)
    {
        String type = json.get("type").getAsString();
        if (!List.of("tfc:pot", "tfc:pot_jam", "tfc:pot_soup").contains(type)) throw new IllegalArgumentException("type " + type);
        List<JsonElement> ingredients = new ArrayList<>();
        for (JsonElement item : json.getAsJsonArray("ingredients"))
        { if (!RecipeIngredient.supports(item)) throw new IllegalArgumentException("ingredient " + item); ingredients.add(item.deepCopy()); }
        if (ingredients.size() > 5) throw new IllegalArgumentException("too many ingredients");
        JsonObject fluid = json.getAsJsonObject("fluid_ingredient");
        Identifier fluidId = Identifier.parse(fluid.get("fluid").getAsString());
        int fluidMb = fluid.get("amount").getAsInt();
        List<RecipeOutput> outputs = new ArrayList<>();
        if (json.has("item_output")) for (JsonElement output : json.getAsJsonArray("item_output"))
            outputs.add(RecipeOutput.CODEC.parse(ops, output).getOrThrow());
        JsonObject fluidOut = json.has("fluid_output") ? json.getAsJsonObject("fluid_output") : null;
        JsonObject sealed = json.has("sealed_result") ? json.getAsJsonObject("sealed_result") : null;
        JsonObject unsealed = json.has("unsealed_result") ? json.getAsJsonObject("unsealed_result") : null;
        if (outputs.size() > 5 || fluidMb < 1 || json.get("duration").getAsInt() < 1) throw new IllegalArgumentException("invalid sizes");
        if (outputs.stream().anyMatch(RecipeOutput::dependsOnInput) && outputs.size() != ingredients.size()) throw new IllegalArgumentException("input/output size mismatch");
        return new Recipe(id, type, List.copyOf(ingredients), fluidId, fluidMb, json.get("temperature").getAsFloat(), json.get("duration").getAsInt(),
            List.copyOf(outputs), fluidOut == null ? "" : fluidOut.get("id").getAsString(), fluidOut == null ? 0 : fluidOut.get("amount").getAsInt(),
            !json.has("uses_all_fluid") || json.get("uses_all_fluid").getAsBoolean(),
            sealed == null ? "" : sealed.get("id").getAsString(), unsealed == null ? "" : unsealed.get("id").getAsString(),
            sealed == null ? 0 : sealed.get("count").getAsInt(), json.has("texture") ? json.get("texture").getAsString() : "");
    }
    static Recipe find(List<ItemStack> stacks, FluidVariant fluid, long amount, ServerLevel level)
    {
        for (Recipe recipe : recipes) if (recipe.matches(stacks, fluid, amount, level)) return recipe;
        return null;
    }
    record Recipe(Identifier id, String type, List<JsonElement> ingredients, Identifier fluid, int fluidMb, float temperature, int duration,
        List<RecipeOutput> outputs, String outputFluid, int outputMb, boolean usesAllFluid,
        String sealed, String unsealed, int servings, String texture)
    {
        Recipe withId(Identifier value)
        {
            return new Recipe(value, type, ingredients, fluid, fluidMb, temperature, duration, outputs, outputFluid, outputMb,
                usesAllFluid, sealed, unsealed, servings, texture);
        }
        boolean fallback() { return type.equals("tfc:pot_soup"); }
        boolean matches(List<ItemStack> stacks, FluidVariant variant, long amount, ServerLevel level)
        {
            if (variant.isBlank() || !fluid.equals(BuiltInRegistries.FLUID.getKey(variant.getFluid())) || amount < fluidMb * (FluidConstants.BUCKET / 1000)) return false;
            List<ItemStack> occupied = stacks.stream().filter(stack -> !stack.isEmpty()).toList();
            return occupied.size() == ingredients.size() && match(occupied, level, 0, new boolean[occupied.size()]);
        }
        private boolean match(List<ItemStack> stacks, ServerLevel level, int index, boolean[] used)
        {
            if (index == ingredients.size()) return true;
            for (int i = 0; i < stacks.size(); i++) if (!used[i] && RecipeIngredient.matches(ingredients.get(index), stacks.get(i), level))
            { used[i] = true; if (match(stacks, level, index + 1, used)) return true; used[i] = false; }
            return false;
        }
    }
}
