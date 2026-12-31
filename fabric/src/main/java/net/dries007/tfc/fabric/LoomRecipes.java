/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.google.gson.JsonElement;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Loom matching uses the current vanilla recipe manager, including datapack reloads. */
final class LoomRecipes
{
    static void register() { LoomMachineRecipe.register(); }
    static Recipe find(ItemStack input, ServerLevel level)
    {
        return level.getServer().getRecipeManager().getRecipeFor(LoomMachineRecipe.TYPE, new LoomMachineRecipe.Input(input, level), level)
            .map(holder -> holder.value().withId(holder.id().identifier())).orElse(null);
    }
    record Recipe(Identifier id, JsonElement ingredient, int count, RecipeOutput result, int steps, Identifier texture) {}
}
