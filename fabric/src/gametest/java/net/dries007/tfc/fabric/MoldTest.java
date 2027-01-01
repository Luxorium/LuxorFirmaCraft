/* Licensed under the EUPL, Version 1.2. Adapted from src/test MoldTest. */
package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;

import static net.dries007.tfc.fabric.TestSetup.*;

public class MoldTest
{
    @GameTest
    public void fillAndDrainWhileCold(GameTestHelper test)
    {
        var level = test.getLevel();
        var holder = new SimpleContainer(new ItemStack(LFC.item("ceramic/ingot_mold")));
        var storage = context(holder).find(FluidStorage.ITEM);
        var copper = FluidVariant.of(BuiltInRegistries.FLUID.getOptional(LFC.id("metal/copper")).orElseThrow());
        test.assertTrue(storage != null && Casting.moldCapacity(holder.getItem(0)) == 100, "Mold fluid storage");
        transfer(test, holder, storage, copper, 100 * MB, 100 * MB);
        transfer(test, holder, storage, copper, -100 * MB, 0);
        var stack = holder.getItem(0);
        var charge = stack.get(Casting.METAL);
        test.assertTrue(charge != null && charge.amount() == 100 && charge.metal(level).equals("copper"), "Copper contents");
        test.assertTrue(!charge.molten(level, level.getGameTime(), false) &&
            charge.temperature(level, level.getGameTime(), false) == 0f, "Cold cast");

        // Fabric uses the casting recipe for solid extraction. The transfer API only handles molten metal.
        var input = CraftingInput.of(1, 1, List.of(stack));
        var recipe = CastingCraftingRecipe.INSTANCE;
        test.assertTrue(recipe.matches(input, level), "Cold mold must match without draining");
        var cast = RecipeContext.with(level, null, false, () -> recipe.assemble(input));
        test.assertTrue(cast.is(LFC.item("metal/ingot/copper")) && stack.has(Casting.METAL), "Cast preview");
        holder.setItem(0, RecipeContext.with(level, null, true, () -> recipe.getRemainingItems(input)).getFirst());
        test.assertTrue(!holder.getItem(0).has(Casting.METAL), "Solid extraction left copper");
        test.succeed();
    }
}
