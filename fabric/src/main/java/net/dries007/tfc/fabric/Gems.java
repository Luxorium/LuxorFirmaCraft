/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.Level;

final class Gems
{
    private static final String[] NAMES = {"amethyst", "diamond", "emerald", "lapis_lazuli", "opal", "pyrite", "ruby", "sapphire", "topaz"};
    private static Item sandpaper;

    /** Names the smithing trim that a gem or ingot gives. */
    static net.minecraft.resources.ResourceKey<net.minecraft.world.item.equipment.trim.TrimMaterial> trim(String name)
    { return net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.TRIM_MATERIAL, LFC.id(name)); }

    static void register()
    {
        for (String name : NAMES) LFC.item("gem/" + name, p -> new Item(p.trimMaterial(trim(name))));
        LFC.item("glue", Item::new);
        sandpaper = LFC.item("sandpaper", properties -> new Item(properties.durability(40)));
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("gem_polishing"), Polishing.SERIALIZER);
    }

    private record Polishing(ShapelessRecipe recipe) implements CraftingRecipe
    {
        private static final RecipeSerializer<Polishing> SERIALIZER = new RecipeSerializer<>(
            ShapelessRecipe.MAP_CODEC.xmap(Polishing::new, Polishing::recipe),
            ShapelessRecipe.STREAM_CODEC.map(Polishing::new, Polishing::recipe));

        @Override
        public NonNullList<ItemStack> getRemainingItems(CraftingInput input)
        {
            final NonNullList<ItemStack> remaining = CraftingRecipe.defaultCraftingReminder(input);
            for (int i = 0; i < input.size(); i++)
            {
                ItemStack stack = input.getItem(i);
                if (stack.is(sandpaper))
                {
                    remaining.set(i, ForgingBonus.damageCraftingRemainder(stack));
                }
            }
            return remaining;
        }

        @Override public boolean matches(CraftingInput input, Level level) { return recipe.matches(input, level); }
        @Override public ItemStack assemble(CraftingInput input) { return recipe.assemble(input); }
        @Override public RecipeSerializer<Polishing> getSerializer() { return SERIALIZER; }
        @Override public CraftingBookCategory category() { return recipe.category(); }
        @Override public PlacementInfo placementInfo() { return recipe.placementInfo(); }
        @Override public List<RecipeDisplay> display() { return recipe.display(); }
        @Override public boolean showNotification() { return recipe.showNotification(); }
        @Override public String group() { return recipe.group(); }
    }
}
