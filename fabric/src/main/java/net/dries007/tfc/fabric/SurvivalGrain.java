/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.MapCodec;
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
import net.minecraft.network.codec.StreamCodec;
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
    private static final SurvivalGrain INSTANCE = new SurvivalGrain();
    private static final RecipeSerializer<SurvivalGrain> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));
    private static final TagKey<Item> KNIFE = TagKey.create(Registries.ITEM, Identifier.parse("c:tools/knife"));
    private static final Map<Item, Process> PROCESSES = new HashMap<>();

    // CraftingRecipe.assemble has no level. Sample the shared calendar once per server tick.
    private static long playerTicks;

    static void register()
    {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, LFC.id("grain_processing"), SERIALIZER);
        ServerTickEvents.START_SERVER_TICK.register(server -> playerTicks = CalendarSystem.playerTicks(server.overworld()));
        try (var reader = new InputStreamReader(Objects.requireNonNull(Survival.class.getResourceAsStream("/tfc/survival/grain.json")), StandardCharsets.UTF_8))
        {
            JsonParser.parseReader(reader).getAsJsonObject().entrySet().forEach(entry -> {
                final JsonObject json = entry.getValue().getAsJsonObject();
                final Item source = LFC.item(Identifier.parse(entry.getKey()).getPath());
                final Item result = LFC.item(Identifier.parse(json.get("result").getAsString()).getPath());
                PROCESSES.put(source, new Process(result, json.get("knife").getAsBoolean()));
            });
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public boolean matches(CraftingInput input, Level level)
    {
        if (input.ingredientCount() < 2) return false;
        Process process = null;
        ItemStack tool = ItemStack.EMPTY;
        for (ItemStack stack : input.items())
        {
            if (stack.isEmpty()) continue;
            final Process candidate = PROCESSES.get(stack.getItem());
            if (candidate == null)
            {
                if (!tool.isEmpty()) return false;
                tool = stack;
            }
            else
            {
                if (process != null && candidate != process) return false;
                if (level instanceof ServerLevel server && Survival.isRotten(server, stack)) return false;
                process = candidate;
            }
        }
        if (process == null || tool.isEmpty()) return false;
        return process.knife ? input.ingredientCount() == 2 && tool.is(KNIFE)
            : input.ingredientCount() <= 9 && drainWater(tool) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input)
    {
        ItemStack oldest = ItemStack.EMPTY;
        long date = Long.MAX_VALUE;
        for (ItemStack stack : input.items())
        {
            if (!PROCESSES.containsKey(stack.getItem())) continue;
            final long created = stack.getOrDefault(SurvivalFood.TYPE, SurvivalFood.UNDATED).creationDate();
            if (oldest.isEmpty() || (created >= 0 && created < date))
            {
                oldest = stack;
                date = created >= 0 ? created : Long.MAX_VALUE;
            }
        }
        if (oldest.isEmpty()) return ItemStack.EMPTY;
        final Process process = PROCESSES.get(oldest.getItem());
        final ItemStack result = new ItemStack(process.result, input.ingredientCount() - 1);
        return process.knife ? Survival.copyAge(playerTicks, oldest, result) : Survival.copyAgeFromAll(playerTicks,
            input.items().stream().filter(stack -> PROCESSES.containsKey(stack.getItem())).toList(), result);
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input)
    {
        final NonNullList<ItemStack> remainders = CraftingRecipe.defaultCraftingReminder(input);
        for (int slot = 0; slot < input.size(); slot++)
        {
            final ItemStack stack = input.getItem(slot);
            if (stack.isEmpty()) continue;
            final Process process = PROCESSES.get(stack.getItem());
            if (process != null && process.knife) remainders.set(slot, new ItemStack(LFC.item("straw")));
            if (process == null && !stack.is(KNIFE))
            {
                final ItemStack drained = drainWater(stack);
                if (drained != null) remainders.set(slot, drained);
            }
            if (stack.is(KNIFE)) remainders.set(slot, ForgingBonus.damageCraftingRemainder(stack));
        }
        return remainders;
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

    private record Process(Item result, boolean knife) {}
}
