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
import java.util.Map;
import java.util.Objects;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;

final class Casting
{
    static final int CAPACITY = 3000;
    static final int SLOTS = 4;
    static final int SLOT_LIMIT = 16;
    static final DataComponentType<Charge> METAL = DataComponentType.<Charge>builder().persistent(Charge.CODEC).build();

    private static final Map<String, Map<String, Recipe>> RECIPES = recipes();

    record Recipe(int amount, String output, float chance) {}

    /** Snapshot the alloy. Never mutate a data component shared by two item stacks. */
    record Charge(int amount, Map<String, Double> content, String metal, float initial, long start)
    {
        static final Codec<Charge> CODEC = RecordCodecBuilder.create(i -> i.group(
            MetalAlloy.CODEC.fieldOf("alloy").forGetter(Charge::alloy),
            Codec.FLOAT.fieldOf("temperature").forGetter(Charge::initial),
            Codec.LONG.fieldOf("tick").forGetter(Charge::start)
        ).apply(i, Charge::new));

        Charge(MetalAlloy alloy, float temperature, long tick)
        {
            this(alloy.amount(), alloy.content(), alloy.result(), temperature, tick);
        }

        MetalAlloy alloy()
        {
            return new MetalAlloy(amount, content);
        }

        float capacity(boolean vessel)
        {
            return 1.2f + Metals.specificHeat(metal) * amount * (vessel ? 0.7f : 1f);
        }

        float temperature(long now, boolean vessel)
        {
            return HeatCapability.adjustTemp(initial, capacity(vessel), now - start);
        }

        boolean molten(long now, boolean vessel)
        {
            return temperature(now, vessel) > Metals.temperature(metal());
        }
    }

    private static Map<String, Map<String, Recipe>> recipes()
    {
        try (var reader = new InputStreamReader(Objects.requireNonNull(Casting.class.getResourceAsStream("/tfc/casting.json")), StandardCharsets.UTF_8))
        {
            return new Gson().fromJson(reader, new TypeToken<Map<String, Map<String, Recipe>>>() {});
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    static void register()
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("casting_metal"), METAL);
        LFC.item("brass_bell", p -> new Item(p.useBlockDescriptionPrefix()));
        LFC.item("bronze_bell", p -> new Item(p.useBlockDescriptionPrefix()));
        CastingMenu.register();
        PotteryKiln.registerCasting(Casting::canFire, Casting::fire);
    }

    static boolean isVessel(ItemStack stack)
    {
        return stack.getItem() instanceof VesselItem;
    }

    static Recipe recipe(ItemStack mold, String metal)
    {
        final String key = BuiltInRegistries.ITEM.getKey(mold.getItem()).toString();
        return RECIPES.getOrDefault(key, Map.of()).get(metal);
    }

    static boolean canFire(ItemStack stack)
    {
        if (stack.has(METAL)) return true;
        return isVessel(stack) && !stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).equals(ItemContainerContents.EMPTY);
    }

    static MetalAlloy ingredients(ItemContainerContents items, int heat)
    {
        final MetalAlloy alloy = new MetalAlloy();
        for (ItemStack input : items.nonEmptyItemCopyStream().toList())
        {
            final Metals.Melt melt = Metals.melt(input);
            if (melt == null || melt.temperature() > heat || input.getCount() > SLOT_LIMIT) return null;
            final int units = melt.amount() * input.getCount();
            if (units <= 0 || alloy.fill(melt.metal(), units, CAPACITY) != units) return null;
        }
        return alloy.amount() == 0 ? null : alloy;
    }

    static ItemStack fire(ItemStack stack, int celsius, Level level)
    {
        if (!canFire(stack)) return stack;
        final Charge old = stack.get(METAL);
        final MetalAlloy alloy = old != null ? old.alloy()
            : ingredients(stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY), celsius);
        if (alloy == null || Metals.temperature(alloy.result()) >= celsius
            || old != null && old.temperature(level.getGameTime(), isVessel(stack)) >= celsius) return stack;
        final ItemStack output = stack.copy();
        output.remove(DataComponents.CONTAINER);
        output.set(METAL, new Charge(alloy, celsius, level.getGameTime()));
        return output;
    }

    /** A firepit consumes the ingredient only when the entire melt fits in the receiver. */
    static ItemStack fill(ItemStack vessel, String metal, int amount, int celsius, Level level)
    {
        if (vessel.getCount() != 1 || amount <= 0 || vessel.has(DataComponents.CONTAINER)
            || !Metals.exists(metal) || celsius < Metals.temperature(metal)) return ItemStack.EMPTY;
        final int limit = isVessel(vessel) ? CAPACITY : capacity(vessel, metal);
        if (limit == 0) return ItemStack.EMPTY;
        final Charge old = vessel.get(METAL);
        final MetalAlloy alloy = old == null ? new MetalAlloy() : old.alloy();
        if (alloy.fill(metal, amount, limit) != amount) return ItemStack.EMPTY;
        final ItemStack output = vessel.copy();
        output.set(METAL, new Charge(alloy, celsius, level.getGameTime()));
        return output;
    }

    static int capacity(ItemStack target, String metal)
    {
        if (target.isEmpty()) return 0;
        final Charge existing = target.get(METAL);
        if (existing != null && !metal.equals(existing.metal())) return 0;
        if (isVessel(target)) return target.has(DataComponents.CONTAINER) ? 0 : CAPACITY;
        final Recipe recipe = recipe(target, metal);
        return recipe == null ? 0 : recipe.amount;
    }

    static void pour(ItemStack source, ItemStack target, long now)
    {
        final Charge from = source.get(METAL);
        if (from == null || source == target || target.getCount() != 1) return;
        final boolean vessel = isVessel(source);
        if (!from.molten(now, vessel)) return;
        final String metal = from.metal();
        final int limit = capacity(target, metal);
        final Charge previous = target.get(METAL);
        if (limit == 0 || previous != null && previous.amount >= limit) return;
        final MetalAlloy to = previous == null ? new MetalAlloy() : previous.alloy();
        final MetalAlloy remaining = from.alloy();
        if (to.fill(metal, 1, limit) != 1 || remaining.drain(1) != 1) return;
        final float heat = from.temperature(now, vessel);
        if (remaining.amount() == 0) source.remove(METAL);
        else source.set(METAL, new Charge(remaining, heat, now));
        final boolean intoVessel = isVessel(target);
        final float current = previous == null ? 0 : previous.temperature(now, intoVessel);
        final float capacity = previous == null ? 1.2f : previous.capacity(intoVessel);
        final float unit = Metals.specificHeat(metal);
        target.set(METAL, new Charge(to, (current * capacity + heat * unit) / (capacity + unit), now));
    }
}
