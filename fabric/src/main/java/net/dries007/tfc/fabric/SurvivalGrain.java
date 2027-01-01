/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

final class SurvivalGrain extends CustomRecipe
{
    private static final MapCodec<SurvivalGrain> CODEC = RecordCodecBuilder.<SurvivalGrain>mapCodec(instance -> instance.group(
        BuiltInRegistries.ITEM.byNameCodec().fieldOf("input").forGetter(recipe -> recipe.ingredient),
        BuiltInRegistries.ITEM.byNameCodec().fieldOf("result").forGetter(recipe -> recipe.result),
        Codec.intRange(1, 8).fieldOf("batch").forGetter(recipe -> recipe.batch),
        Codec.BOOL.fieldOf("knife").forGetter(recipe -> recipe.knife)
    ).apply(instance, SurvivalGrain::new)).validate(recipe -> recipe.knife && recipe.batch != 1
        ? DataResult.error(() -> "Grain threshing takes one crop") : DataResult.success(recipe));
    private static final RecipeSerializer<SurvivalGrain> SERIALIZER = new RecipeSerializer<>(CODEC, RecipeSync.json(CODEC.codec()));
    private static final TagKey<Item> KNIFE = TagKey.create(Registries.ITEM, Identifier.parse("c:tools/knife"));

    final Item ingredient;
    final Item result;
    final int batch;
    final boolean knife;
    private static long playerTicks;

    private SurvivalGrain(Item ingredient, Item result, int batch, boolean knife)
    {
        this.ingredient = ingredient;
        this.result = result;
        this.batch = batch;
        this.knife = knife;
    }

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("grain_processing"), SERIALIZER);
        ServerTickEvents.START_SERVER_TICK.register(server -> playerTicks = CalendarSystem.playerTicks(server.overworld()));
    }

    @Override
    public boolean matches(CraftingInput input, Level level)
    {
        if (input.ingredientCount() != batch + 1) return false;
        ItemStack tool = ItemStack.EMPTY;
        for (ItemStack stack : input.items())
        {
            if (stack.isEmpty()) continue;
            if (stack.is(ingredient))
            {
                if (level instanceof ServerLevel server && Survival.isRotten(server, stack)) return false;
            }
            else
            {
                if (!tool.isEmpty()) return false;
                tool = stack;
            }
        }
        return !tool.isEmpty() && (knife ? tool.is(KNIFE) : drainWater(tool) != null);
    }

    @Override
    public ItemStack assemble(CraftingInput input)
    {
        final var sources = input.items().stream().filter(stack -> stack.is(ingredient)).toList();
        if (sources.size() != batch) return ItemStack.EMPTY;
        final ItemStack output = new ItemStack(result, batch);
        final ServerLevel level = RecipeContext.level();
        final long now = level == null ? playerTicks : CalendarSystem.playerTicks(level);
        return knife ? Survival.copyAge(now, sources.getFirst(), output) : Survival.copyAgeFromAll(now, sources, output);
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input)
    {
        final NonNullList<ItemStack> remaining = CraftingRecipe.defaultCraftingReminder(input);
        for (int slot = 0; slot < input.size(); slot++)
        {
            final ItemStack stack = input.getItem(slot);
            if (stack.isEmpty()) continue;
            if (stack.is(ingredient))
            {
                if (knife)
                {
                    final ItemStack straw = new ItemStack(LFC.item("straw"));
                    if (RecipeContext.remainder()) RecipeContext.extraProduct(straw);
                    else remaining.set(slot, straw);
                }
            }
            else if (knife) remaining.set(slot, ForgingBonus.damageCraftingRemainder(stack));
            else
            {
                final ItemStack drained = drainWater(stack);
                if (drained != null) remaining.set(slot, drained);
            }
        }
        return remaining;
    }

    /** Simulates a recipe drain on a detached copy and returns its committed remainder. */
    private static ItemStack drainWater(ItemStack input)
    {
        if (input.isEmpty()) return null;
        final class Slot extends SingleStackStorage
        {
            private ItemStack stack = input.copyWithCount(1);
            @Override protected ItemStack getStack() { return stack; }
            @Override protected void setStack(ItemStack value) { stack = value; }
        }
        final Slot slot = new Slot();
        final var context = ContainerItemContext.ofSingleSlot(slot);
        final var storage = context.find(FluidStorage.ITEM);
        if (storage == null) return null;
        boolean drained = false;
        try (Transaction transaction = Transaction.openOuter())
        {
            if (extractWater(storage, transaction))
            {
                transaction.commit();
                drained = true;
            }
        }
        return drained ? slot.stack.copy() : null;
    }

    static boolean extractWater(Storage<FluidVariant> storage, TransactionContext transaction)
    {
        for (var view : storage.nonEmptyViews())
        {
            final FluidVariant fluid = view.getResource();
            if (fluid.getFluid() == Fluids.WATER)
                return storage.extract(fluid, FluidConstants.BUCKET / 10, transaction) == FluidConstants.BUCKET / 10;
        }
        return false;
    }

    @Override
    public RecipeSerializer<SurvivalGrain> getSerializer()
    {
        return SERIALIZER;
    }
}
