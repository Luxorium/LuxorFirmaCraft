/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Map;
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
import net.minecraft.server.level.ServerLevel;

final class Casting
{
    static final int CAPACITY = 3000;
    static final int SLOTS = 4;
    static final int SLOT_LIMIT = 16;
    static final DataComponentType<Charge> METAL = DataComponentType.<Charge>builder().persistent(Charge.CODEC)
        .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.fromCodecWithRegistriesTrusted(Charge.CODEC)).build();

    record Recipe(int amount, String output, float chance, ItemStack stack) {}

    /** Snapshot the alloy. Never mutate a data component shared by two item stacks. */
    record Charge(int amount, Map<String, Double> content, float initial, long start)
    {
        static final Codec<Charge> CODEC = RecordCodecBuilder.create(i -> i.group(
            MetalAlloy.CODEC.fieldOf("alloy").forGetter(Charge::alloy),
            Codec.FLOAT.fieldOf("temperature").forGetter(Charge::initial),
            Codec.LONG.fieldOf("tick").forGetter(Charge::start)
        ).apply(i, Charge::new));

        Charge(MetalAlloy alloy, float temperature, long tick)
        {
            this(alloy.amount(), alloy.content(), temperature, tick);
        }

        MetalAlloy alloy()
        {
            return new MetalAlloy(amount, content);
        }

        String metal(Level level)
        {
            return alloy().result(level);
        }

        float capacity(Level level, boolean vessel)
        {
            return 1.2f + Metals.specificHeat(metal(level)) * amount * (vessel ? 0.7f : 1f);
        }

        float temperature(Level level, long now, boolean vessel)
        {
            return HeatCapability.adjustTemp(initial, capacity(level, vessel), now - start);
        }

        boolean molten(Level level, long now, boolean vessel)
        {
            final String result = metal(level);
            if (vessel && !Metals.exists(result)) return false;
            final float current = temperature(level, now, vessel), melting = Metals.temperature(result);
            // Upstream molds can drain at the melting point; vessels require a
            // temperature strictly above it before their alloy can be poured.
            return vessel ? current > melting : current >= melting;
        }
    }

    static void register()
    {
        PotteryMetalFluids.register();
        PotteryMetalStorage.register();
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("casting_metal"), METAL);
        CastingRecipe.register();
        CastingMenu.register();
        PotteryKiln.registerCasting(Casting::canFire, Casting::fire);
    }

    static boolean isVessel(ItemStack stack)
    {
        return stack.getItem() instanceof VesselItem;
    }

    static Recipe recipe(Level level, ItemStack mold, String metal)
    {
        if (level instanceof ServerLevel server)
        {
            final CastingRecipe.Input input = new CastingRecipe.Input(mold, metal);
            return server.recipeAccess().getRecipeFor(CastingRecipe.TYPE, input, server)
                .map(holder -> {
                    final CastingRecipe found = holder.value();
                    final ItemStack result = found.result().create();
                    return new Recipe(found.fluid().amount(), BuiltInRegistries.ITEM.getKey(result.getItem()).toString(), found.chance(), result);
                }).orElse(null);
        }
        final CastingRecipe.Input input = new CastingRecipe.Input(mold, metal);
        for (CastingRecipe found : MetallurgyRecipes.casting())
        {
            if (!found.matches(input, level)) continue;
            final ItemStack result = found.result().create();
            return new Recipe(found.fluid().amount(), BuiltInRegistries.ITEM.getKey(result.getItem()).toString(), found.chance(), result);
        }
        return null;
    }

    static boolean canFire(ItemStack stack)
    {
        if (stack.getItem() instanceof MoldItem && MoldItem.hasLegacyFluid(stack)) return true;
        if (stack.has(METAL) || isVessel(stack) && stack.has(PotteryLegacyComponents.VESSEL)) return true;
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
        if (!(level instanceof ServerLevel server) || !canFire(stack)) return stack;
        if (!isVessel(stack) && stack.has(DataComponents.CONTAINER)) return stack;
        if (stack.getItem() instanceof MoldItem && !MoldItem.migrate(stack, level)) return stack;
        if (isVessel(stack) && (!VesselItem.migrate(stack, level) || !VesselItem.validContents(stack))) return stack;
        final Charge old = stack.get(METAL);
        final MetalAlloy alloy = old == null ? new MetalAlloy() : old.alloy();
        final var stored = net.minecraft.core.NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(stored);
        boolean changed = false;
        for (int slot = 0; slot < SLOTS; slot++)
        {
            final ItemStack input = stored.get(slot);
            if (input.isEmpty()) continue;
            final var recipeInput = new FirepitHeatingRecipe.Input(input);
            final FirepitHeatingRecipe recipe = server.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE, recipeInput, server)
                .map(holder -> holder.value()).orElse(null);
            if (recipe == null || recipe.temperature() > celsius) continue;
            final var product = recipe.output();
            ItemStack item = recipe.assemble(recipeInput);
            if (!product.item().isEmpty() && item.isEmpty()) continue;
            if (!product.fluid().isEmpty())
            {
                final var fluid = net.minecraft.resources.Identifier.tryParse(product.fluid());
                if (fluid == null) continue;
                final String metal = MetalAlloy.fluidKey(fluid);
                if (!Metals.exists(metal)) continue;
                int units = product.amount();
                if (recipe.useDurability() && input.isDamageableItem() && input.getMaxDamage() > 0)
                    units = (int) (units * (1f - (float) input.getDamageValue() / input.getMaxDamage()));
                final long total = (long) units * input.getCount();
                if (total < 0 || total > Integer.MAX_VALUE || alloy.amount() + total > CAPACITY) continue;
                if (alloy.fill(metal, (int) total, CAPACITY) != total) continue;
            }
            if (!item.isEmpty())
            {
                if (product.chance() < 1 && server.getRandom().nextFloat() >= product.chance()) item = ItemStack.EMPTY;
                else
                {
                    item.setCount(Math.min(item.getCount(), Math.min(SLOT_LIMIT, item.getMaxStackSize())));
                    if (product.copyFood()) item = Survival.copyAge(server, input, item);
                    HeatComponent.setTemperature(item, level, celsius);
                }
            }
            stored.set(slot, item);
            changed = true;
        }
        final boolean hotter = old != null && old.temperature(level, level.getGameTime(), isVessel(stack)) < celsius;
        if (!changed && !hotter) return stack;
        final ItemStack output = stack.copy();
        if (stored.stream().allMatch(ItemStack::isEmpty)) output.remove(DataComponents.CONTAINER);
        else output.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(stored));
        if (alloy.amount() > 0) output.set(METAL, new Charge(alloy, celsius, level.getGameTime()));
        return output;
    }

    /** Upstream adds the incoming fluid heat capacity after the receiving fluid handler updates. */
    private static float mixTemperature(ItemStack target, Charge previous, MetalAlloy after, String metal, int amount, float incoming, Level level, long now)
    {
        final boolean vessel = isVessel(target);
        final HeatComponent base = target.get(HeatComponent.TYPE);
        final long tick = level instanceof ServerLevel server ? CalendarSystem.playerTicks(server) : now;
        final float current = previous == null ? base == null ? 0f : base.temperature(target, tick) : previous.temperature(level, now, vessel);
        // Mold.fill updates its heat capacity immediately; vessel.fill retains the prior capacity.
        final float capacity = vessel ? previous == null ? 1.2f : previous.capacity(level, true) : new Charge(after, current, now).capacity(level, false);
        final float added = Metals.specificHeat(metal) * amount;
        if (added <= 0 || !Float.isFinite(added) || capacity <= 0) return current;
        return Float.isInfinite(capacity) ? current : (current * capacity + incoming * added) / (capacity + added);
    }

    /** A firepit consumes the ingredient only when the entire melt fits in the receiver. */
    static ItemStack fill(ItemStack vessel, String metal, int amount, int celsius, Level level)
    {
        if (vessel.getCount() != 1 || amount <= 0 || vessel.has(PotteryLegacyComponents.VESSEL) || isVessel(vessel) && !VesselItem.validContents(vessel)
            || !isVessel(vessel) && vessel.has(DataComponents.CONTAINER) || !Metals.exists(metal) || celsius < Metals.temperature(metal)) return ItemStack.EMPTY;
        // Mold migration can rewrite the stack, so perform even the capacity
        // check on a detached copy. Simulations and failed fills stay atomic.
        final ItemStack output = vessel.copy();
        final int limit = isVessel(output) ? CAPACITY : capacity(level, output, metal);
        if (limit == 0) return ItemStack.EMPTY;
        final Charge old = output.get(METAL);
        final MetalAlloy alloy = old == null ? new MetalAlloy() : old.alloy();
        if (alloy.fill(metal, amount, limit) != amount) return ItemStack.EMPTY;
        output.set(METAL, new Charge(alloy, mixTemperature(output, old, alloy, metal, amount, celsius, level, level.getGameTime()), level.getGameTime()));
        return output;
    }

    static int capacity(Level level, ItemStack target, String metal)
    {
        if (target.isEmpty()) return 0;
        if (target.getItem() instanceof MoldItem && !MoldItem.migrate(target, level)) return 0;
        final Charge existing = target.get(METAL);
        if (isVessel(target)) return target.has(PotteryLegacyComponents.VESSEL) || !VesselItem.validContents(target) ? 0 : CAPACITY;
        if (!(target.getItem() instanceof MoldItem)) return 0;
        if (existing != null && !metal.equals(existing.metal(level))) return 0;
        final String path = BuiltInRegistries.ITEM.getKey(target.getItem()).getPath();
        final String tag = path.equals("ceramic/bell_mold") ? "usable_in_bell_mold"
            : path.equals("ceramic/ingot_mold") || path.equals("ceramic/fire_ingot_mold") ? "usable_in_ingot_mold"
            : "usable_in_tool_head_mold";
        final var id = MetalAlloy.fluidId(metal);
        final var fluid = id == null ? null : BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        if (fluid == null || !fluid.builtInRegistryHolder().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, LFC.id(tag)))) return 0;
        return moldCapacity(target);
    }

    static int moldCapacity(ItemStack mold)
    {
        if (!(mold.getItem() instanceof MoldItem)) return 0;
        final String path = BuiltInRegistries.ITEM.getKey(mold.getItem()).getPath();
        return path.equals("ceramic/sword_blade_mold") || path.equals("ceramic/mace_head_mold") ? 200 : 100;
    }

    static void pour(Level level, ItemStack source, ItemStack target, long now)
    {
        final Charge from = source.get(METAL);
        if (from == null || source == target || target.getCount() != 1 || isVessel(source) && !VesselItem.validContents(source)) return;
        final boolean vessel = isVessel(source);
        if (!from.molten(level, now, vessel)) return;
        final String metal = from.metal(level);
        final int limit = capacity(level, target, metal);
        final Charge previous = target.get(METAL);
        if (limit == 0 || previous != null && previous.amount >= limit) return;
        final MetalAlloy to = previous == null ? new MetalAlloy() : previous.alloy();
        final MetalAlloy remaining = from.alloy();
        if (to.fill(metal, 1, limit) != 1 || remaining.drain(1) != 1) return;
        final float heat = from.temperature(level, now, vessel);
        if (remaining.amount() == 0)
        {
            source.remove(METAL);
            storePotteryHeat(source, level, heat);
        }
        else source.set(METAL, new Charge(remaining, heat, now));
        target.set(METAL, new Charge(to, mixTemperature(target, previous, to, metal, 1, heat, level, now), now));
    }

    static void storePotteryHeat(ItemStack stack, Level level, float heat)
    {
        final long now = level instanceof ServerLevel server ? CalendarSystem.playerTicks(server) : level.getGameTime();
        stack.set(HeatComponent.TYPE, new HeatComponent(1.2f, heat, heat > 0 ? now : 0));
    }
}
