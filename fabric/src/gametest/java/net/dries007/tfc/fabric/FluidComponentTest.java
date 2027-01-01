/* Licensed under the EUPL, Version 1.2. Adapted from src/test FluidComponentTest and WoodenBucketTest. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;

import static net.dries007.tfc.fabric.TestSetup.*;

public class FluidComponentTest
{
    private static final FluidVariant WATER = FluidVariant.of(Fluids.WATER);

    @GameTest
    public void fillAndDrain(GameTestHelper test)
    {
        var lava = FluidVariant.of(Fluids.LAVA);
        var salt = FluidVariant.of(BuiltInRegistries.FLUID.getOptional(LFC.id("salt_water")).orElseThrow());
        check(test, 0, WATER, 100, 100);
        check(test, 0, WATER, 1500, 1000);
        check(test, 300, WATER, 100, 400);
        check(test, 300, WATER, 1000, 1000);
        check(test, 1000, WATER, 400, 1000);
        check(test, 0, lava, 300, 0);
        check(test, 300, lava, 1000, 300);
        check(test, 300, salt, 400, 300);
        check(test, 0, WATER, -300, 0);
        check(test, 300, WATER, -100, 200);
        check(test, 300, WATER, -300, 0);
        check(test, 300, WATER, -600, 0);
        check(test, 1000, WATER, -600, 400);
        check(test, 1000, WATER, -1600, 0);
        test.succeed();
    }

    private static void check(GameTestHelper test, int initial, FluidVariant variant, int request, int expected)
    {
        var before = new ItemStack(LFC.item("wooden_bucket"));
        var holder = new SimpleContainer(before.copy());
        var storage = context(holder).find(FluidStorage.ITEM);
        if (initial > 0) transfer(test, holder, storage, WATER, initial * MB, initial * MB);
        transfer(test, holder, storage, variant, request * MB, Math.abs(expected - initial) * MB);
        var fluid = PotteryJug.content(holder.getItem(0));
        test.assertValueEqual(fluid.amount(), expected * MB, "Wooden bucket contents");
        test.assertTrue(expected == 0 ? fluid.variant().isBlank() : fluid.variant().equals(WATER), "Wooden bucket fluid");
        if (expected != 0) transfer(test, holder, storage, WATER, -1500 * MB, expected * MB);
        test.assertTrue(ItemStack.matches(before, holder.getItem(0)), "Empty bucket differs from original " + holder.getItem(0).getComponentsPatch());
    }
}
