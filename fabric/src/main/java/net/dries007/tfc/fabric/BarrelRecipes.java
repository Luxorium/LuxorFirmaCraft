/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

final class BarrelRecipes
{
    private static final long PER_MB = FluidConstants.BUCKET / 1000;
    private static volatile List<Recipe> recipes = List.of();

    static void register()
    {
        BarrelMachineRecipe.register();
        ServerLifecycleEvents.SERVER_STARTING.register(BarrelRecipes::refresh);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> { if (success) refresh(server); });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> recipes = List.of());
    }
    private static void refresh(net.minecraft.server.MinecraftServer server)
    {
        recipes = server.getRecipeManager().getRecipes().stream()
            .filter(holder -> holder.value() instanceof BarrelMachineRecipe)
            .map(holder -> ((BarrelMachineRecipe) holder.value()).value().withId(holder.id().identifier()))
            .sorted(java.util.Comparator.comparing(Recipe::id)).toList();
    }

    static Recipe find(ItemStack item, FluidVariant fluid, long amount, ServerLevel level)
    {
        for (Recipe recipe : recipes)
            if (!recipe.instant && recipe.addedFluid == null && recipe.addedTag == null && recipe.matches(item, fluid, amount, level)) return recipe;
        return null;
    }

    static Recipe findById(Identifier id)
    {
        if (id == null) return null;
        for (Recipe recipe : recipes) if (id.equals(recipe.id)) return recipe;
        // The old reload listener indexed data/tfc/tfc/barrel_recipe without
        // its folder prefix. Preserve saved active treatments across migration.
        if (!id.getPath().startsWith("barrel/"))
        {
            Identifier migrated = Identifier.fromNamespaceAndPath(id.getNamespace(), "barrel/" + id.getPath());
            for (Recipe recipe : recipes) if (migrated.equals(recipe.id)) return recipe;
        }
        return null;
    }

    static Recipe findInstant(ItemStack item, FluidVariant fluid, long amount, ServerLevel level)
    {
        for (Recipe recipe : recipes)
            if (recipe.instant && recipe.addedFluid == null && recipe.addedTag == null && recipe.matches(item, fluid, amount, level)
                && (recipe.inputItems == 0 || recipe.outputFluid == null || amount / recipe.inputFluid <= item.getCount() / recipe.inputItems)) return recipe;
        return null;
    }

    static Recipe findMix(FluidVariant primary, long primaryAmount, FluidVariant added, long addedAmount)
    {
        for (Recipe recipe : recipes)
            if (recipe.instant && (recipe.addedFluid != null || recipe.addedTag != null) && recipe.matches(ItemStack.EMPTY, primary, primaryAmount, null)
                && addedAmount >= recipe.addedAmount && matchesFluid(recipe.addedFluid, recipe.addedTag, added)) return recipe;
        return null;
    }

    static Recipe parse(JsonObject json)
    {
        return parse(json, JsonOps.INSTANCE);
    }

    static Recipe parse(JsonObject json, DynamicOps<JsonElement> ops)
    {
        final String type = text(json, "type");
        final boolean sealed = "tfc:barrel_sealed".equals(type);
        final boolean mixed = "tfc:barrel_instant_fluid".equals(type);
        final boolean instant = mixed || "tfc:barrel_instant".equals(type);
        if (!sealed && !instant) return null;
        if (!keys(json, "type", "duration", "input_fluid", "input_item", "output_item", "output_fluid", "sound", "primary_fluid", "added_fluid", "on_seal", "on_unseal")
            || (sealed && !json.has("duration"))) return null;
        final JsonObject inFluid = object(json, mixed ? "primary_fluid" : "input_fluid");
        if (inFluid == null || !inFluid.has("amount")) return null;
        final int fluidMb = inFluid.get("amount").getAsInt();
        final String fluid = text(inFluid, "fluid"), fluidTag = text(inFluid, "tag");
        if (fluidMb <= 0 || (fluid == null) == (fluidTag == null) || inFluid.size() != 2) return null;
        final JsonObject added = mixed ? object(json, "added_fluid") : null;
        final String addedFluid = added == null ? null : text(added, "fluid");
        final String addedTag = added == null ? null : text(added, "tag");
        final int addedMb = added == null || !added.has("amount") ? 0 : added.get("amount").getAsInt();
        if (mixed && (added == null || addedMb <= 0 || (addedFluid == null) == (addedTag == null) || added.size() != 2)) return null;
        final JsonElement inItem = json.get("input_item");
        int count = 0;
        if (inItem != null)
        {
            if (!RecipeIngredient.supports(inItem)) return null;
            count = inItem.isJsonObject() && inItem.getAsJsonObject().has("count") ? inItem.getAsJsonObject().get("count").getAsInt() : 1;
            if (count <= 0) return null;
        }
        final JsonElement rawOutput = json.get("output_item"), rawSeal = json.get("on_seal"), rawUnseal = json.get("on_unseal");
        if ((rawOutput != null && !RecipeOutput.supports(rawOutput)) || (rawSeal != null && !RecipeOutput.supports(rawSeal))
            || (rawUnseal != null && !RecipeOutput.supports(rawUnseal))) return null;
        final RecipeOutput output = rawOutput == null ? null : RecipeOutput.CODEC.parse(ops, rawOutput).result().orElse(null);
        final RecipeOutput onSeal = rawSeal == null ? null : RecipeOutput.CODEC.parse(ops, rawSeal).result().orElse(null);
        final RecipeOutput onUnseal = rawUnseal == null ? null : RecipeOutput.CODEC.parse(ops, rawUnseal).result().orElse(null);
        if ((rawOutput != null && output == null) || (rawSeal != null && onSeal == null) || (rawUnseal != null && onUnseal == null)) return null;
        final JsonObject outFluid = object(json, "output_fluid");
        if (json.has("output_fluid") && outFluid == null) return null;
        final String resultFluid = outFluid == null ? null : text(outFluid, "id");
        final int resultMb = outFluid == null ? 0 : outFluid.has("amount") ? outFluid.get("amount").getAsInt() : 0;
        if (outFluid != null && (resultFluid == null || resultMb <= 0 || !keys(outFluid, "id", "amount"))) return null;
        if (mixed && resultFluid == null) return null;
        final String soundText = text(json, "sound");
        if (json.has("sound") && soundText == null) return null;
        final Identifier sound = soundText == null ? Identifier.parse("minecraft:block.brewing_stand.brew") : parseId(soundText);
        if (BuiltInRegistries.SOUND_EVENT.getOptional(sound).isEmpty()) return null;
        return new Recipe(parseId(fluid), parseId(fluidTag), (long) fluidMb * PER_MB,
            inItem, count, output, parseId(resultFluid), (long) resultMb * PER_MB,
            sealed ? json.get("duration").getAsInt() : 0, instant, parseId(addedFluid), parseId(addedTag),
            (long) addedMb * PER_MB, onSeal, onUnseal, sound, null);
    }

    private static JsonObject object(JsonObject json, String name) { return json.has(name) && json.get(name).isJsonObject() ? json.getAsJsonObject(name) : null; }
    private static String text(JsonObject json, String name) { return json.has(name) && json.get(name).isJsonPrimitive() ? json.get(name).getAsString() : null; }
    private static boolean keys(JsonObject json, String... allowed)
    {
        final var names = java.util.Set.of(allowed);
        return json.keySet().stream().allMatch(names::contains);
    }
    private static Identifier parseId(String text) { return text == null ? null : Identifier.parse(text); }

    static boolean matchesFluid(Identifier fluid, Identifier tag, FluidVariant input)
    {
        if (input.isBlank()) return false;
        if (fluid != null && !fluid.equals(BuiltInRegistries.FLUID.getKey(input.getFluid()))) return false;
        return tag == null || input.getFluid().builtInRegistryHolder().is(TagKey.create(Registries.FLUID, tag));
    }

    record Recipe(Identifier fluid, Identifier fluidTag, long inputFluid, JsonElement ingredient, int inputItems,
                  RecipeOutput outputItem, Identifier outputFluid, long outputFluidAmount, int duration,
                  boolean instant, Identifier addedFluid, Identifier addedTag, long addedAmount,
                  RecipeOutput onSeal, RecipeOutput onUnseal, Identifier sound, Identifier id)
    {
        Recipe withId(Identifier id)
        {
            return new Recipe(fluid, fluidTag, inputFluid, ingredient, inputItems, outputItem, outputFluid,
                outputFluidAmount, duration, instant, addedFluid, addedTag, addedAmount, onSeal, onUnseal, sound, id);
        }
        boolean matches(ItemStack stack, FluidVariant input, long amount, ServerLevel level)
        {
            if (amount < inputFluid || !matchesFluid(fluid, fluidTag, input)) return false;
            if (ingredient != null && (stack.getCount() < inputItems || !RecipeIngredient.matches(ingredient, stack, level))) return false;
            if (!instant && duration <= 0 && ingredient != null && amount / inputFluid < stack.getCount() / inputItems) return false;
            return outputFluid == null || BuiltInRegistries.FLUID.getOptional(outputFluid).filter(f -> f != Fluids.EMPTY).isPresent();
        }
        Fluid resultFluid() { return outputFluid == null ? null : BuiltInRegistries.FLUID.getOptional(outputFluid).orElse(null); }
    }
}
