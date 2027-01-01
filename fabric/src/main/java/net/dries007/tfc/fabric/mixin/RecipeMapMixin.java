/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(RecipeMap.class)
abstract class RecipeMapMixin
{
    @Unique private static final Pattern TFC_SANDWICH = Pattern.compile("crafting/food/(barley|maize|oat|rice|rye|wheat)_bread_jam_sandwich_[jsx]{3}_ja[mr]");

    // Jam can fill more than one slot. Keep the original first match within each
    // overlapping family, leaving unrelated recipes in their registry order.
    @ModifyExpressionValue(method = "create", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/core/HolderLookup;listElements()Ljava/util/stream/Stream;"))
    private static Stream<Holder.Reference<Recipe<?>>> tfc$craftingOrder(Stream<Holder.Reference<Recipe<?>>> entries)
    {
        final var recipes = entries.collect(Collectors.toCollection(ArrayList::new));
        final Map<String, List<Integer>> groups = new HashMap<>();
        for (int i = 0; i < recipes.size(); i++)
        {
            final var entry = recipes.get(i);
            if (!(entry.value() instanceof CraftingRecipe)) continue;
            final Identifier id = entry.key().identifier();
            if (id.getNamespace().equals("tfc"))
            {
                final var match = TFC_SANDWICH.matcher(id.getPath());
                if (match.matches()) groups.computeIfAbsent(match.group(1), key -> new ArrayList<>()).add(i);
                else if (id.getPath().equals("crafting/stick_from_tfc_bamboo")) groups.computeIfAbsent("bamboo", key -> new ArrayList<>()).add(i);
            }
            else if (id.getNamespace().equals("minecraft") && id.getPath().equals("stick_from_bamboo_item"))
                groups.computeIfAbsent("bamboo", key -> new ArrayList<>()).add(i);
        }
        for (List<Integer> group : groups.values())
        {
            final var sorted = group.stream().map(recipes::get)
                .sorted(Comparator.comparingInt(entry -> tfc$legacyOrder(entry.key().identifier()))).toList();
            for (int i = 0; i < group.size(); i++) recipes.set(group.get(i), sorted.get(i));
        }
        return recipes.stream();
    }

    @Unique private static int tfc$legacyOrder(Identifier id)
    {
        // 1.21.1 SimpleJsonResourceReloadListener used HashMap with 16,384 buckets for the base pack.
        final int hash = 31 * id.getNamespace().hashCode() + id.getPath().hashCode();
        return (hash ^ (hash >>> 16)) & 16383;
    }
}
