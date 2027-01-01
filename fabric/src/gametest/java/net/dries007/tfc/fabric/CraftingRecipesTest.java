/* Licensed under the EUPL, Version 1.2. Adapted from src/test CraftingRecipesTest and ToolsTest. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;
import net.dries007.tfc.fabric.common.component.size.Size;
import net.dries007.tfc.fabric.common.component.size.Weight;

public class CraftingRecipesTest
{
    private static final TagKey<Item> TOOLS = TagKey.create(Registries.ITEM, Identifier.parse("c:tools"));

    @GameTest
    public void smallOrLargeTools(GameTestHelper test)
    {
        var invalid = new ArrayList<String>();
        int checked = 0;
        for (Item item : BuiltInRegistries.ITEM)
        {
            var id = BuiltInRegistries.ITEM.getKey(item);
            var stack = new ItemStack(item);
            if (!id.getNamespace().equals("tfc") || !stack.is(TOOLS)) continue;
            var manager = ItemSizeManager.get(stack);
            Size size = manager.getSize(stack);
            Weight weight = manager.getWeight(stack);
            if (!(size == Size.LARGE && weight == Weight.MEDIUM) && !(size == Size.VERY_LARGE && weight == Weight.VERY_HEAVY))
                invalid.add(id + " " + size + "/" + weight);
            checked++;
        }
        test.assertTrue(checked > 0 && invalid.isEmpty(), "Tool sizes " + invalid);
        test.succeed();
    }

    @GameTest
    public void damageToolsAndRequirePrimary(GameTestHelper test)
    {
        var consumesTools = Set.of("minecraft:fire_charge", "tfc:crafting/add_large_bait", "tfc:crafting/add_small_bait");
        var missingPrimary = new ArrayList<String>();
        var missingDamage = new ArrayList<String>();
        int advanced = 0, damage = 0;
        for (var holder : test.getLevel().recipeAccess().getRecipes())
        {
            if (!(holder.value() instanceof CraftingRecipe recipe)) continue;
            var key = holder.id().identifier();
            String id = key.toString();
            // TestSetup loaded BuiltinRecipes only. Exclude untouched vanilla recipes such as dispenser (consumes a bow).
            if (key.getNamespace().equals("minecraft") && test.getLevel().getServer().getResourceManager()
                .getResource(key.withPath("recipe/" + key.getPath() + ".json")).orElseThrow().sourcePackId().equals("vanilla")) continue;
            if (recipe instanceof MetalPlating plating)
            {
                var metal = key.getPath().substring(key.getPath().lastIndexOf('/') + 1);
                var sheet = new ItemStack(LFC.item("metal/sheet/" + metal));
                var hammer = new ItemStack(LFC.item("metal/hammer/copper"));
                var input = CraftingInput.of(3, 3, List.of(ItemStack.EMPTY, sheet, hammer, sheet, new ItemStack(Items.OAK_PLANKS),
                    sheet, ItemStack.EMPTY, sheet, ItemStack.EMPTY));
                test.assertTrue(plating.matches(input, test.getLevel()), "Plating inputs " + metal);
                var returned = plating.getRemainingItems(input).get(2);
                test.assertTrue(returned.is(hammer.getItem()) && returned.getDamageValue() == 1 && hammer.getDamageValue() == 0,
                    "Damaged hammer remainder " + metal);
                continue;
            }
            if (recipe instanceof AdvancedShapelessRecipe shapeless)
            {
                if (shapeless.primary.isEmpty()) missingPrimary.add(id);
                advanced++;
            }
            if (consumesTools.contains(id) || id.startsWith("tfc:crafting/wood/sewing_table/")) continue;
            Optional<RecipeOutput> remainder = recipe instanceof AdvancedShapedRecipe shaped ? shaped.remainder
                : recipe instanceof AdvancedShapelessRecipe shapeless ? shapeless.remainder : Optional.empty();
            if (remainder.isPresent() && remainder.get().modifiers().stream().anyMatch(m -> m.type().equals("tfc:damage_crafting_remainder")))
            {
                damage++;
                continue;
            }
            if (recipe.placementInfo().ingredients().stream().flatMap(ingredient -> ingredient.items())
                .map(holderItem -> new ItemStack(holderItem.value())).anyMatch(stack -> stack.isDamageableItem() && stack.is(TOOLS)))
                missingDamage.add(id);
        }
        test.assertTrue(advanced > 0 && missingPrimary.isEmpty(), "Advanced shapeless recipes without primary " + missingPrimary);
        test.assertTrue(damage > 0 && missingDamage.isEmpty(), "Recipes consuming tools " + missingDamage);
        test.succeed();
    }
}
