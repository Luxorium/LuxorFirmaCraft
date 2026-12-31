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
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.Level;

record MetalPlating(ShapedRecipe recipe) implements CraftingRecipe
{
    private static final TagKey<Item> HAMMER = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/hammer"));
    private static final RecipeSerializer<MetalPlating> SERIALIZER = new RecipeSerializer<>(
        ShapedRecipe.MAP_CODEC.xmap(MetalPlating::new, MetalPlating::recipe),
        ShapedRecipe.STREAM_CODEC.map(MetalPlating::new, MetalPlating::recipe));

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("metal_plating"), SERIALIZER);
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input)
    {
        final NonNullList<ItemStack> remainders = CraftingRecipe.defaultCraftingReminder(input);
        for (int slot = 0; slot < input.size(); slot++)
        {
            final ItemStack ingredient = input.getItem(slot);
            if (ingredient.is(HAMMER))
            {
                final ItemStack hammer = ingredient.copyWithCount(1);
                if (hammer.isDamageableItem())
                {
                    if (hammer.nextDamageWillBreak()) return remainders;
                    hammer.setDamageValue(hammer.getDamageValue() + 1);
                }
                remainders.set(slot, hammer);
                break;
            }
        }
        return remainders;
    }

    @Override
    public boolean matches(CraftingInput input, Level level)
    {
        return recipe.matches(input, level);
    }

    @Override
    public ItemStack assemble(CraftingInput input)
    {
        return recipe.assemble(input);
    }

    @Override
    public RecipeSerializer<MetalPlating> getSerializer()
    {
        return SERIALIZER;
    }

    @Override
    public CraftingBookCategory category()
    {
        return recipe.category();
    }

    @Override
    public PlacementInfo placementInfo()
    {
        return recipe.placementInfo();
    }

    @Override
    public List<RecipeDisplay> display()
    {
        return recipe.display();
    }

    @Override
    public boolean showNotification()
    {
        return recipe.showNotification();
    }

    @Override
    public String group()
    {
        return recipe.group();
    }
}
