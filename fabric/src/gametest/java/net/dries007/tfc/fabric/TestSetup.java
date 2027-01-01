/* Licensed under the EUPL, Version 1.2. Adapted from src/test TestSetup. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.dries007.tfc.fabric.util.data.DataManagers;

/** Fabric's GameTest server runs the providers' generated packs through the normal load path before any test. */
public class TestSetup
{
    static final TagKey<Item> RAW_MEAT = TagKey.create(Registries.ITEM, Identifier.parse("c:foods/raw_meat"));

    static final long MB = FluidConstants.BUCKET / 1000;

    static ContainerItemContext context(SimpleContainer holder)
    {
        return ContainerItemContext.ofSingleSlot(ContainerStorage.of(holder, null).getSlot(0));
    }

    static <T> void transfer(GameTestHelper test, SimpleContainer holder, Storage<T> storage,
                             T resource, long request, long expected)
    {
        var before = holder.getItem(0).copy();
        for (boolean commit : new boolean[] {false, true})
        {
            try (var tx = Transaction.openOuter())
            {
                long actual = request > 0 ? storage.insert(resource, request, tx) : storage.extract(resource, -request, tx);
                test.assertValueEqual(actual, expected, "Transferred " + resource + " into/from " + before);
                if (commit) tx.commit();
            }
            if (!commit || expected == 0)
                test.assertTrue(ItemStack.matches(before, holder.getItem(0)), "Simulation or rejected transfer mutated " + before);
        }
    }

    @GameTest
    public void beforeAll(GameTestHelper test)
    {
        var level = test.getLevel();
        ItemStack beef = new ItemStack(LFC.item("food/beef"));
        test.assertTrue(beef.is(RAW_MEAT), "Item tags");
        test.assertTrue(LFC.block("rock/raw/granite").defaultBlockState().is(Forge.INSULATION), "Block tags");
        test.assertTrue(BuiltInRegistries.FLUID.get(TagKey.create(Registries.FLUID, LFC.id("molten_metals"))).orElseThrow().size() > 0, "Fluid tags");
        test.assertTrue(DataManagers.heat(beef) != null && SurvivalFood.profile(beef) != null, "Heat and food providers");
        test.assertTrue(!level.recipeAccess().getRecipes().isEmpty(), "Server recipes");
        test.succeed();
    }
}
