/* Licensed under the EUPL, Version 1.2. Adapted from src/test HeatingItemTest. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;

public class HeatingItemTest
{
    @GameTest
    public void cookMeat(GameTestHelper test)
    {
        var level = test.getLevel();
        int count = 0;
        for (var meat : BuiltInRegistries.ITEM.get(TestSetup.RAW_MEAT).orElseThrow())
        {
            if (BuiltInRegistries.ITEM.getKey(meat.value()).getNamespace().equals("minecraft")) continue;
            var stack = meat.value().getDefaultInstance();
            HeatComponent.setTemperature(stack, level, 1600f);
            var heat = stack.get(HeatComponent.TYPE);
            test.assertTrue(heat != null && heat.temperature(stack, CalendarSystem.playerTicks(level)) == 1600f, "Heat not achieved for " + stack);
            test.assertTrue(level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE,
                new FirepitHeatingRecipe.Input(stack), level).isPresent(), "No heating recipe for " + stack);
            count++;
        }
        test.assertTrue(count > 0, "No meats found");
        test.succeed();
    }
}
