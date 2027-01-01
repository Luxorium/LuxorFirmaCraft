/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

/** Component-aware crafting examples shared by recipe viewers, with no dependency on either API. */
record CraftingExamples(List<List<ItemStack>> inputs, int width, int height, int primary, List<ItemStack> outputs, List<ItemStack> extra)
{
    static CraftingExamples of(AdvancedShapelessRecipe recipe)
    {
        final List<List<ItemStack>> inputs = inputs(recipe.ingredients.stream().map(java.util.Optional::of).toList(), recipe.conditions);
        int primary = -1;
        for (int i = 0; recipe.primary.isPresent() && primary < 0 && i < inputs.size(); i++)
            if (recipe.ingredients.get(i).equals(recipe.primary.get()) || inputs.get(i).stream().anyMatch(stack -> recipe.primary.get().test(stack))) primary = i;
        return of(inputs, 0, 0, primary, recipe.result, recipe.remainder);
    }

    static CraftingExamples of(AdvancedShapedRecipe recipe)
    {
        return of(inputs(recipe.shape.ingredients(), recipe.conditions), recipe.shape.width(), recipe.shape.height(),
            recipe.inputRow * recipe.shape.width() + recipe.inputColumn, recipe.result, recipe.remainder);
    }

    static CraftingExamples of(SurvivalGrain recipe)
    {
        final var source = List.of(JeiStacks.fresh(new ItemStack(recipe.ingredient)));
        final var inputs = new ArrayList<>(java.util.Collections.nCopies(recipe.batch, source));
        if (recipe.knife) inputs.add(JeiStacks.tag("c:tools/knife"));
        else inputs.addFirst(JeiStacks.items(com.google.gson.JsonParser.parseString("{type:'tfc:fluid_content',fluid:{fluid:'minecraft:water',amount:100}}")));
        final var output = JeiStacks.fresh(new ItemStack(recipe.result, recipe.batch));
        final List<ItemStack> byproducts = recipe.knife ? List.of(new ItemStack(LFC.item("straw"))) : List.of();
        return new CraftingExamples(inputs, 0, 0, recipe.knife ? 1 : 0, List.of(output), byproducts);
    }

    private static List<List<ItemStack>> inputs(List<java.util.Optional<Ingredient>> ingredients, List<RecipeCondition> conditions)
    {
        final List<List<ItemStack>> inputs = new ArrayList<>();
        for (var ingredient : ingredients) inputs.add(ingredient.map(JeiStacks::items).orElse(List.of()));
        for (RecipeCondition condition : conditions) inputs.set(condition.index(), JeiStacks.constrain(condition.ingredient(), inputs.get(condition.index())));
        return inputs;
    }

    static CraftingExamples of(List<List<ItemStack>> inputs, int width, int height, int primary, RecipeOutput result, java.util.Optional<RecipeOutput> remainder)
    {
        final boolean valid = primary >= 0 && primary < inputs.size();
        if (valid && result.modifiers().stream().anyMatch(modifier -> modifier.type().equals("tfc:flower_cutting")))
        {
            // A plain cutting has no source plant. Use the same flower set as shearing in the world.
            var choices = new ArrayList<ItemStack>();
            for (var block : net.minecraft.core.registries.BuiltInRegistries.BLOCK)
            {
                var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
                if (!id.getNamespace().equals("tfc") || !id.getPath().startsWith("plant/")
                    || !block.defaultBlockState().is(net.minecraft.tags.BlockTags.FLOWERS)) continue;
                var flower = new ItemStack(block);
                if (flower.isEmpty()) continue;
                var cutting = JeiStacks.stack("flower_cutting");
                cutting.set(FlowerCutting.PLANT, new FlowerCutting.Plant(flower));
                choices.add(cutting);
            }
            if (!choices.isEmpty()) inputs.set(primary, choices);
        }
        final List<ItemStack> outputs = JeiStacks.outputs(result, valid && !result.modifiers().isEmpty() ? inputs.get(primary) : List.of());
        final List<ItemStack> extra = remainder.stream().flatMap(value -> value.modifiers().stream()).flatMap(modifier -> modifier.extra().stream()).map(template -> template.create()).toList();
        return new CraftingExamples(inputs, width, height, valid && result.dependsOnInput() ? primary : -1, outputs, extra);
    }
}
