/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** Recipe viewer entry for crafting that one special recipe handles on the server. It never crafts anything. */
final class JeiDisplayRecipe extends CustomRecipe
{
    final List<List<ItemStack>> inputs;
    final List<ItemStack> outputs;
    private final RecipeSerializer<? extends CustomRecipe> serializer;

    private JeiDisplayRecipe(List<List<ItemStack>> inputs, List<ItemStack> outputs, RecipeSerializer<? extends CustomRecipe> serializer)
    {
        this.inputs = List.copyOf(inputs);
        this.outputs = List.copyOf(outputs);
        this.serializer = serializer;
    }

    /** Lists the grain, dough and glass recipes under their upstream names. */
    static List<RecipeHolder<CraftingRecipe>> all()
    {
        final List<RecipeHolder<CraftingRecipe>> result = new ArrayList<>();
        final var water = com.google.gson.JsonParser.parseString("{type:'tfc:fluid_content',fluid:{fluid:'minecraft:water',amount:100}}");
        SurvivalGrain.PROCESSES.forEach((item, process) -> {
            final List<ItemStack> grain = List.of(JeiStacks.fresh(new ItemStack(item)));
            final String name = "crafting/" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(process.result()).getPath();
            final var serializer = SurvivalGrain.INSTANCE.getSerializer();
            if (process.knife())
            {
                result.add(holder(name, List.of(grain, JeiStacks.tag("c:tools/knife")), List.of(JeiStacks.fresh(new ItemStack(process.result()))), serializer));
                return;
            }
            for (int count = 1; count <= 8; count++)
            {
                final List<List<ItemStack>> inputs = new ArrayList<>(java.util.Collections.nCopies(count, grain));
                inputs.addFirst(JeiStacks.items(water));
                result.add(holder(name + "_" + count, inputs, List.of(JeiStacks.fresh(new ItemStack(process.result(), count))), serializer));
            }
        });
        for (String pipe : List.of("blowpipe", "ceramic_blowpipe"))
        {
            final List<ItemStack> batches = JeiStacks.tag("tfc:glass_batches");
            result.add(holder("crafting/" + pipe + "_with_glass", List.of(List.of(JeiStacks.stack(pipe)), batches),
                batches.stream().map(batch -> GlassBatchRecipe.load(JeiStacks.stack(pipe), batch)).toList(), GlassBatchRecipe.INSTANCE.getSerializer()));
        }
        return result;
    }

    private static RecipeHolder<CraftingRecipe> holder(String name, List<List<ItemStack>> inputs, List<ItemStack> outputs, RecipeSerializer<? extends CustomRecipe> serializer)
    {
        return new RecipeHolder<>(ResourceKey.create(Registries.RECIPE, LFC.id(name)), new JeiDisplayRecipe(inputs, outputs, serializer));
    }

    @Override public boolean matches(CraftingInput input, Level level) { return false; }
    @Override public ItemStack assemble(CraftingInput input) { return ItemStack.EMPTY; }
    @Override public RecipeSerializer<? extends CustomRecipe> getSerializer() { return serializer; }
}
