/* Licensed under the EUPL, Version 1.2. Adapted from src/test VesselTest. */
package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;

import static net.dries007.tfc.fabric.TestSetup.*;

public class VesselTest
{
    private static ItemStack vessel(ItemStack... contents)
    {
        var stack = new ItemStack(LFC.item("ceramic/vessel"));
        if (contents.length != 0) stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(contents)));
        return stack;
    }

    @GameTest
    public void insertExtractAndHeatLock(GameTestHelper test)
    {
        var holder = new SimpleContainer(vessel());
        var ctx = context(holder);
        var storage = (SlottedStorage<ItemVariant>) ctx.find(ItemStorage.ITEM);
        var rock = ItemVariant.of(LFC.item("rock/loose/chert"));
        test.assertTrue(ctx.find(FluidStorage.ITEM) != null && storage.getSlotCount() == 4, "Vessel handlers");
        var first = storage.getSlot(0);
        var second = storage.getSlot(1);
        transfer(test, holder, first, rock, 5, 5);
        transfer(test, holder, first, rock, 16, 11);
        test.assertValueEqual(first.getAmount(), 16L, "Full slot");
        transfer(test, holder, first, rock, -5, 5);
        transfer(test, holder, first, rock, -64, 11);
        transfer(test, holder, second, rock, 32, 16);
        transfer(test, holder, second, rock, -16, 16);
        transfer(test, holder, first, rock, 5, 5);
        HeatComponent.setTemperature(holder.getItem(0), test.getLevel(), 10);
        transfer(test, holder, first, rock, -64, 0);
        transfer(test, holder, second, rock, 5, 0);
        test.assertTrue(first.getAmount() == 5 && second.getAmount() == 0, "Hot contents changed");
        test.succeed();
    }

    @GameTest
    public void foodExpiry(GameTestHelper test)
    {
        var holder = new SimpleContainer(vessel());
        var storage = context(holder).find(ItemStorage.ITEM);
        var banana = new ItemStack(LFC.item("food/banana"));
        long now = CalendarSystem.playerTicks(test.getLevel());
        SurvivalFood.date(banana, now);
        var profile = SurvivalFood.profile(banana);
        long before = banana.get(SurvivalFood.TYPE).remaining(profile, now);
        transfer(test, holder, storage, ItemVariant.of(banana), 1, 1);
        var contents = holder.getItem(0).get(DataComponents.CONTAINER);
        var stored = contents.nonEmptyItemCopyStream().findFirst().orElseThrow();
        test.assertTrue(stored.get(SurvivalFood.TYPE).remaining(profile, now) > before, "No preservation");
        var outside = storage.iterator().next().getResource();
        transfer(test, holder, storage, outside, -64, 1);
        test.assertValueEqual(outside.toStack().get(SurvivalFood.TYPE).remaining(profile, now), before, "Changed expiry after extraction");
        test.succeed();
    }

    private static ItemStack ore(String name, int count)
    {
        return new ItemStack(LFC.item("ore/" + name), count);
    }

    private static float melting(ServerLevel level, ItemStack item)
    {
        return level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE, new FirepitHeatingRecipe.Input(item), level)
            .orElseThrow().value().temperature();
    }

    // Advance a relative clock instead of advancing the server or other tests' calendars.
    private static int heat(float temperature, float capacity, float target)
    {
        int ticks = 0;
        while (temperature < target && ticks < 1_000_000)
        {
            temperature = HeatCapability.adjustTemp(HeatCapability.addTemp(temperature, capacity, 1600, 3), capacity, 1);
            ticks++;
        }
        return ticks;
    }

    @GameTest
    public void heatCopper(GameTestHelper test)
    {
        var rich = ore("rich_native_copper", 16);
        heatCopper(test, 1467, 883, ore("small_native_copper", 1));
        heatCopper(test, 2850, 1261, ore("normal_native_copper", 4));
        heatCopper(test, 8476, 3192, rich);
        heatCopper(test, 30827, 10248, rich, rich, rich, rich);
        test.succeed();
    }

    private static void heatCopper(GameTestHelper test, int expected, int reheat, ItemStack... ores)
    {
        var level = test.getLevel();
        var stack = vessel(ores);
        float melt = melting(level, ores[0]), target = PotteryKiln.maxTemperature();
        float capacity = 1.2f + Casting.solidCapacity(stack), temperature = 0;
        int ticks = 0;
        while (temperature < melt && ticks < 1_000_000)
        {
            temperature = HeatCapability.addTemp(temperature, capacity, 1600, 3);
            if (temperature >= melt)
            {
                stack = Casting.fire(stack, temperature, level);
                capacity = stack.get(Casting.METAL).capacity(level, true);
            }
            temperature = HeatCapability.adjustTemp(temperature, capacity, 1);
            ticks++;
            if (stack.has(Casting.METAL)) break;
        }
        test.assertValueEqual(ticks + heat(temperature, capacity, target), expected, "Ore heating ticks " + stack);
        test.assertValueEqual(heat(0, capacity, target), reheat, "Liquid heating ticks " + stack);
    }

    @GameTest
    public void coolCopper(GameTestHelper test)
    {
        var rich = ore("rich_native_copper", 16);
        cool(test, 504, false, false, "copper", ore("small_native_copper", 1));
        cool(test, 719, false, false, "copper", ore("normal_native_copper", 4));
        cool(test, 1824, false, false, "copper", rich);
        cool(test, 5851, false, false, "copper", rich, rich, rich, rich);
        cool(test, 560, true, true, "copper", rich);
        cool(test, 2219, false, true, "copper", rich, rich, rich, rich);
        cool(test, 100, true, true, "copper", ore("normal_native_copper", 4));
        test.succeed();
    }

    @GameTest
    public void coolAlloys(GameTestHelper test)
    {
        var rich = ore("rich_native_copper", 16);
        cool(test, 100, true, true, "bronze", ore("small_native_copper", 9), ore("small_cassiterite", 1));
        cool(test, 100, true, true, "bismuth_bronze", ore("small_native_copper", 5), ore("small_sphalerite", 3), ore("small_bismuthinite", 2));
        cool(test, 100, true, true, "black_bronze", ore("small_native_copper", 6), ore("small_native_silver", 2), ore("small_native_gold", 2));
        cool(test, 1540, true, true, "bronze", rich, rich, ore("rich_native_copper", 8), ore("rich_cassiterite", 4));
        cool(test, 1750, true, true, "bismuth_bronze", rich, ore("rich_native_copper", 10), ore("rich_bismuthinite", 10), ore("rich_sphalerite", 14));
        cool(test, 2235, false, true, "black_bronze", rich, rich, ore("rich_native_gold", 16), ore("rich_native_silver", 16));
        test.succeed();
    }

    private static void cool(GameTestHelper test, int ticks, boolean empty, boolean drain, String metal, ItemStack... ores)
    {
        var level = test.getLevel();
        var source = Casting.fire(vessel(ores), PotteryKiln.maxTemperature(), level);
        var target = vessel();
        long now = level.getGameTime();
        for (int i = 1; i <= ticks; i++)
        {
            Casting.coolForPour(level, source, now + i);
            var charge = source.get(Casting.METAL);
            test.assertTrue(charge != null && charge.molten(level, now + i, true) && metal.equals(charge.metal(level)), metal + " at tick " + i);
            if (drain)
            {
                Casting.pour(level, source, target, now + i);
                var received = target.get(Casting.METAL);
                test.assertTrue(received != null && received.amount() == i && metal.equals(received.metal(level)), "Pour at " + i);
            }
        }
        var remainder = source.get(Casting.METAL);
        test.assertTrue(empty ? remainder == null : remainder != null && !remainder.molten(level, now + ticks + 1, true), "Final state " + metal + " at " + ticks);
    }

    @GameTest
    public void clay(GameTestHelper test)
    {
        var clay = new ItemStack(Items.CLAY);
        var melt = melting(test.getLevel(), clay);
        test.assertValueEqual(heat(0, Metals.heat(clay).capacity(), melt), 350, "Clay");
        test.assertValueEqual(heat(0, 1.2f + Casting.solidCapacity(vessel(clay, clay, clay, clay)), melt), 1924, "Four clay slots");
        int[] times = {1190, 1924, 2903, 4862};
        int i = 0;
        for (int count : new int[] {1, 4, 8, 16})
            test.assertValueEqual(heat(0, 1.2f + Casting.solidCapacity(vessel(clay.copyWithCount(count))), melt), times[i++], "Vessel with " + count + " clay");
        test.succeed();
    }

    @GameTest
    public void workingTime(GameTestHelper test)
    {
        int[] times = {1358, 2715, 2193, 4386};
        int i = 0;
        for (var metal : List.of("bronze", "wrought_iron"))
            for (var part : List.of("ingot", "double_ingot"))
            {
                var stack = new ItemStack(LFC.item("metal/" + part + "/" + metal));
                var definition = Metals.heat(stack);
                var heat = new HeatComponent(0, melting(test.getLevel(), stack), 0);
                int ticks = 0;
                while (heat.temperature(stack, ticks) > definition.forgingTemperature() && ticks < 1_000_000) ticks++;
                test.assertValueEqual(ticks, times[i++], "Workable ticks " + stack);
            }
        test.succeed();
    }
}
