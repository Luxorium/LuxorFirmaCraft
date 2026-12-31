/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Set;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;

/** Predicates for the upstream ingredient forms used by live recipes. */
final class RecipeIngredient
{
    static boolean supports(JsonElement value)
    {
        if (value == null || value.isJsonNull()) return false;
        if (value.isJsonArray())
        {
            JsonArray children = value.getAsJsonArray();
            if (children.isEmpty()) return false;
            for (JsonElement child : children) if (!supports(child)) return false;
            return true;
        }
        if (value.isJsonPrimitive()) return value.getAsJsonPrimitive().isString() && validId(value.getAsString());
        if (!value.isJsonObject()) return false;
        JsonObject object = value.getAsJsonObject();
        try
        {
            if (object.has("count") && (object.get("count").getAsInt() < 1)) return false;
            if (!object.has("type"))
            {
                if (object.has("item")) return keys(object, "item", "count") && validId(object.get("item").getAsString());
                if (object.has("tag")) return keys(object, "tag", "count") && validId(object.get("tag").getAsString());
                return false;
            }
            return switch (object.get("type").getAsString()) {
                case "tfc:and", "tfc:or", "neoforge:compound" -> keys(object, "type", "children", "count") && object.has("children") && object.get("children").isJsonArray() && supports(object.get("children"));
                case "tfc:not_rotten", "tfc:rotten" -> keys(object, "type", "count");
                case "tfc:has_trait", "tfc:lacks_trait" -> keys(object, "type", "trait", "count") && object.has("trait") && validId(object.get("trait").getAsString());
                case "tfc:heat" -> keys(object, "type", "min", "max", "count") && (object.has("min") || object.has("max"))
                    && (!object.has("min") || nonnegative(object.get("min"))) && (!object.has("max") || nonnegative(object.get("max")));
                case "tfc:fluid_content" -> keys(object, "type", "fluid", "count") && fluidSpec(object.get("fluid"));
                default -> false;
            };
        }
        catch (RuntimeException e) { return false; }
    }

    static boolean matches(JsonElement value, ItemStack stack, ServerLevel level)
    {
        return !stack.isEmpty() && supports(value) && matchesValidated(value, stack, level);
    }

    /** Called only for decoded, validated inputs. Re-evaluate tags and stack data on every use. */
    static boolean matchesValidated(JsonElement value, ItemStack stack, ServerLevel level)
    {
        if (value.isJsonArray())
        {
            for (JsonElement child : value.getAsJsonArray()) if (matchesValidated(child, stack, level)) return true;
            return false;
        }
        if (value.isJsonPrimitive()) return matchesId(value.getAsString(), stack);
        JsonObject object = value.getAsJsonObject();
        if (object.has("item")) return matchesId(object.get("item").getAsString(), stack);
        if (object.has("tag")) return matchesId("#" + object.get("tag").getAsString(), stack);
        return switch (object.get("type").getAsString()) {
            case "tfc:and" -> {
                for (JsonElement child : object.getAsJsonArray("children"))
                    if (!matchesValidated(child, stack, level)) yield false;
                yield true;
            }
            case "tfc:or", "neoforge:compound" -> matchesValidated(object.get("children"), stack, level);
            case "tfc:not_rotten" -> level != null && !Survival.isRotten(level, stack);
            case "tfc:rotten" -> level != null && Survival.isRotten(level, stack);
            case "tfc:has_trait" -> Survival.hasTrait(stack, Identifier.parse(object.get("trait").getAsString()));
            case "tfc:lacks_trait" -> !Survival.hasTrait(stack, Identifier.parse(object.get("trait").getAsString()));
            case "tfc:heat" -> {
                HeatComponent heat = stack.get(HeatComponent.TYPE);
                if (heat != null && level == null && heat.lastTick() != -1) yield false;
                float temperature = heat == null ? 0 : heat.lastTick() == -1 ? heat.lastTemperature() : heat.temperature(stack, CalendarSystem.playerTicks(level));
                yield (!object.has("min") || temperature >= object.get("min").getAsFloat())
                    && (!object.has("max") || temperature <= object.get("max").getAsFloat());
            }
            case "tfc:fluid_content" -> fluidMatches(object.getAsJsonObject("fluid"), stack);
            default -> false;
        };
    }

    private static boolean fluidMatches(JsonObject spec, ItemStack stack)
    {
        String name = spec.get("fluid").getAsString();
        Identifier id = Identifier.tryParse(name.startsWith("#") ? name.substring(1) : name);
        if (id == null) return false;
        TagKey<Fluid> tag = name.startsWith("#") ? TagKey.create(Registries.FLUID, id) : null;
        long required = spec.get("amount").getAsLong() * FluidConstants.BUCKET / 1000L;
        var storage = ContainerItemContext.withConstant(stack.copyWithCount(1)).find(FluidStorage.ITEM);
        if (storage == null) return false;
        for (var view : storage)
        {
            if (view.isResourceBlank() || view.getAmount() < required) continue;
            Fluid fluid = view.getResource().getFluid();
            if (tag == null ? id.equals(BuiltInRegistries.FLUID.getKey(fluid)) : fluid.defaultFluidState().is(tag)) return true;
        }
        return false;
    }
    private static boolean matchesId(String name, ItemStack stack)
    {
        Identifier id = Identifier.tryParse(name.startsWith("#") ? name.substring(1) : name);
        return id != null && (name.startsWith("#") ? stack.is(TagKey.create(Registries.ITEM, id)) : id.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())));
    }
    private static boolean fluidSpec(JsonElement value)
    {
        if (value == null || !value.isJsonObject()) return false;
        JsonObject spec = value.getAsJsonObject();
        return keys(spec, "fluid", "amount") && spec.has("fluid") && spec.has("amount") && validId(spec.get("fluid").getAsString()) && spec.get("amount").getAsLong() > 0;
    }
    private static boolean validId(String value) { return Identifier.tryParse(value.startsWith("#") ? value.substring(1) : value) != null; }
    private static boolean nonnegative(JsonElement value) { float n = value.getAsFloat(); return Float.isFinite(n) && n >= 0; }
    private static boolean keys(JsonObject object, String... allowed) { return Set.of(allowed).containsAll(object.keySet()); }
}
