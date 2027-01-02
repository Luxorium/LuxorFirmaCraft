/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.ServerConfig;
import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.Map;
import java.util.List;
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
    static final int SLOTS = 4;
    static final int SLOT_LIMIT = 16;
    static final DataComponentType<Charge> METAL = DataComponentType.<Charge>builder().persistent(Charge.CODEC)
        .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.fromCodecWithRegistriesTrusted(Charge.CODEC)).build();

    record Recipe(int amount, RecipeOutput provider, float chance)
    {
        ItemStack assemble(ItemStack mold, Level level)
        {
            return provider.applySingle(mold, level instanceof ServerLevel server ? server : null, List.of(mold));
        }
    }

    static void heatResult(ItemStack output, Level level, float temperature)
    {
        if (output.isEmpty()) return;
        final HeatComponent previous = output.get(HeatComponent.TYPE);
        final long now = level instanceof ServerLevel server ? CalendarSystem.playerTicks(server) : level.getGameTime();
        if (previous == null || previous.temperature(output, now) < temperature)
            HeatComponent.setTemperature(output, level, temperature);
    }

    /** Snapshot the alloy. Never mutate a data component shared by two item stacks. */
    record Charge(int amount, Map<String, Double> content, float initial, long start, float solids, long playerStart)
    {
        static final Codec<Charge> CODEC = RecordCodecBuilder.create(i -> i.group(
            MetalAlloy.CODEC.fieldOf("alloy").forGetter(Charge::alloy),
            Codec.FLOAT.fieldOf("temperature").forGetter(Charge::initial),
            Codec.LONG.fieldOf("tick").forGetter(Charge::start),
            Codec.floatRange(0, Float.MAX_VALUE).optionalFieldOf("solid_capacity", 0f).forGetter(Charge::solids),
            Codec.LONG.optionalFieldOf("player_tick", Long.MIN_VALUE).forGetter(Charge::playerStart)
        ).apply(i, Charge::new));

        private Charge(MetalAlloy alloy, float temperature, long tick, float solids, long playerStart)
        {
            this(alloy.amount(), alloy.content(), temperature, tick, solids, playerStart);
        }

        static Charge at(Level level, MetalAlloy alloy, float temperature, long tick)
        {
            return at(level, alloy, temperature, tick, 0f);
        }

        static Charge at(Level level, MetalAlloy alloy, float temperature, long tick, float solids)
        {
            return new Charge(alloy, temperature, tick, solids, CalendarSystem.heatTickAt(level, tick));
        }

        // Keep the original game timestamp for older stacks and for a joining client.
        // New pours cool through skipped nights at the same rate as other heated items.
        long elapsed(Level level, long now)
        {
            if (playerStart != Long.MIN_VALUE)
            {
                final long current = CalendarSystem.heatTickAt(level, now);
                if (current != Long.MIN_VALUE) return Math.max(0, current - playerStart);
            }
            return Math.max(0, now - start);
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
            return 1.2f + solids + Metals.specificHeat(metal(level)) * (vessel ? amount * 0.7f : amount);
        }

        float temperature(Level level, long now, boolean vessel)
        {
            return HeatCapability.adjustTemp(initial, capacity(level, vessel), elapsed(level, now));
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
                    return new Recipe(found.fluid().amount(), found.result(), found.chance());
                }).orElse(null);
        }
        final CastingRecipe.Input input = new CastingRecipe.Input(mold, metal);
        for (CastingRecipe found : MetallurgyRecipes.casting())
        {
            if (!found.matches(input, level)) continue;
            return new Recipe(found.fluid().amount(), found.result(), found.chance());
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
            final long units = (long) melt.amount() * input.getCount();
            if (units <= 0 || units > Integer.MAX_VALUE || alloy.fill(melt.metal(), (int) units, TFCConfig.SERVER.smallVesselCapacity.get()) != units) return null;
        }
        return alloy.amount() == 0 ? null : alloy;
    }

    /** Vessel.updateHeatCapacity weights larger batches and includes remaining solids during a partial melt. */
    static float solidCapacity(ItemStack stack)
    {
        final var contents = stack.get(DataComponents.CONTAINER);
        if (contents == null || !isVessel(stack)) return 0;
        int count = 0;
        float total = 0;
        for (ItemStack input : contents.nonEmptyItemCopyStream().toList())
        {
            final HeatComponent heat = input.get(HeatComponent.TYPE);
            final Metals.Heat definition = Metals.heat(input);
            if (heat == null && definition == null) continue;
            float capacity = heat == null ? definition.capacity() : heat.capacity(input);
            if (capacity <= 0 || !Float.isFinite(capacity)) continue;
            count += input.getCount();
            total += capacity * input.getCount();
        }
        return count == 0 ? 0 : total * 0.7f + (total / count) * 0.3f;
    }

    /** The casting component owns the temperature of any molten contents, including between devices. */
    static ItemStack heatInDevice(ServerLevel level, ItemStack stack, float target, float modifier)
    {
        if (isVessel(stack) && (!VesselItem.migrate(stack, level) || !VesselItem.validContents(stack))
            || stack.getItem() instanceof MoldItem && !MoldItem.migrate(stack, level)) return stack;
        final Charge charge = stack.get(METAL);
        final HeatComponent old = stack.get(HeatComponent.TYPE);
        final boolean vessel = isVessel(stack);
        final float capacity = charge == null ? 1.2f + solidCapacity(stack) : charge.capacity(level, vessel);
        final long now = CalendarSystem.playerTicks(level);
        final float previous = charge != null ? charge.temperature(level, level.getGameTime(), vessel)
            : old == null ? 0 : old.temperature(stack, now);
        final float current = HeatCapability.addTemp(previous, capacity, target, modifier);
        if (current <= previous) return stack;
        final ItemStack heated = fire(stack, current, level);
        final Charge after = heated.get(METAL);
        final float updated = after != null ? after.capacity(level, vessel) : heated == stack ? capacity : 1.2f + solidCapacity(heated);
        heated.set(HeatComponent.TYPE, new HeatComponent(updated, current, now));
        return heated;
    }

    static ItemStack fire(ItemStack stack, float celsius, Level level)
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
                if (total < 0 || total > Integer.MAX_VALUE || alloy.amount() + total > TFCConfig.server(level).smallVesselCapacity.get()) continue;
                if (alloy.fill(metal, (int) total, TFCConfig.server(level).smallVesselCapacity.get()) != total) continue;
            }
            item = product.roll(item, input.getCount(), server.getRandom());
            if (!item.isEmpty())
            {
                item.limitSize(Math.min(SLOT_LIMIT, item.getMaxStackSize()));
                if (product.copyFood()) item = Survival.copyAge(server, input, item);
                HeatComponent.setTemperature(item, level, celsius);
            }
            stored.set(slot, item);
            changed = true;
        }
        final boolean hotter = old != null && old.temperature(level, level.getGameTime(), isVessel(stack)) < celsius;
        if (!changed && !hotter) return stack;
        final ItemStack output = stack.copy();
        if (stored.stream().allMatch(ItemStack::isEmpty)) output.remove(DataComponents.CONTAINER);
        else output.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(stored));
        if (alloy.amount() > 0) output.set(METAL, Charge.at(level, alloy, celsius, level.getGameTime(), solidCapacity(output)));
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
        final float capacity = vessel ? previous == null ? 1.2f + solidCapacity(target) : previous.capacity(level, true) : Charge.at(level, after, current, now).capacity(level, false);
        final float added = Metals.specificHeat(metal) * amount;
        if (added <= 0 || !Float.isFinite(added) || capacity <= 0) return current;
        return Float.isInfinite(capacity) ? current : (current * capacity + incoming * added) / (capacity + added);
    }

    /** A firepit consumes the ingredient only when the entire melt fits in the receiver. */
    static ItemStack fill(ItemStack vessel, String metal, int amount, float celsius, Level level)
    {
        if (vessel.getCount() != 1 || amount <= 0 || vessel.has(PotteryLegacyComponents.VESSEL) || isVessel(vessel) && !VesselItem.validContents(vessel)
            || !isVessel(vessel) && vessel.has(DataComponents.CONTAINER) || !Metals.exists(metal) || celsius < Metals.temperature(metal)) return ItemStack.EMPTY;
        // Mold migration can rewrite the stack, so perform even the capacity
        // check on a detached copy. Simulations and failed fills stay atomic.
        final ItemStack output = vessel.copy();
        final int limit = capacity(level, output, metal);
        if (limit == 0) return ItemStack.EMPTY;
        final Charge old = output.get(METAL);
        final MetalAlloy alloy = old == null ? new MetalAlloy() : old.alloy();
        if (alloy.fill(metal, amount, limit) != amount) return ItemStack.EMPTY;
        output.set(METAL, Charge.at(level, alloy, mixTemperature(output, old, alloy, metal, amount, celsius, level, level.getGameTime()), level.getGameTime(), solidCapacity(output)));
        return output;
    }

    static int capacity(Level level, ItemStack target, String metal)
    {
        if (target.isEmpty()) return 0;
        if (target.getItem() instanceof MoldItem && !MoldItem.migrate(target, level)) return 0;
        final Charge existing = target.get(METAL);
        if (isVessel(target)) return target.has(PotteryLegacyComponents.VESSEL) || !VesselItem.validContents(target) ? 0 : TFCConfig.server(level).smallVesselCapacity.get();
        if (!(target.getItem() instanceof MoldItem)) return 0;
        if (existing != null && !metal.equals(existing.metal(level))) return 0;
        final String path = BuiltInRegistries.ITEM.getKey(target.getItem()).getPath();
        final String tag = path.equals("ceramic/bell_mold") ? "usable_in_bell_mold"
            : path.equals("ceramic/ingot_mold") || path.equals("ceramic/fire_ingot_mold") ? "usable_in_ingot_mold"
            : "usable_in_tool_head_mold";
        final var id = MetalAlloy.fluidId(metal);
        final var fluid = id == null ? null : BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        if (fluid == null || !fluid.builtInRegistryHolder().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, LFC.id(tag)))) return 0;
        return moldCapacity(TFCConfig.server(level), target);
    }

    static int moldCapacity(ItemStack mold)
    {
        return moldCapacity(TFCConfig.SERVER, mold);
    }

    static int moldCapacity(ServerConfig config, ItemStack mold)
    {
        if (!(mold.getItem() instanceof MoldItem)) return 0;
        final String path = BuiltInRegistries.ITEM.getKey(mold.getItem()).getPath();
        return switch (path)
        {
            case "ceramic/ingot_mold" -> config.moldIngotCapacity.get();
            case "ceramic/fire_ingot_mold" -> config.moldFireIngotCapacity.get();
            case "ceramic/pickaxe_head_mold" -> config.moldPickaxeHeadCapacity.get();
            case "ceramic/propick_head_mold" -> config.moldPropickHeadCapacity.get();
            case "ceramic/axe_head_mold" -> config.moldAxeHeadCapacity.get();
            case "ceramic/shovel_head_mold" -> config.moldShovelHeadCapacity.get();
            case "ceramic/hoe_head_mold" -> config.moldHoeHeadCapacity.get();
            case "ceramic/chisel_head_mold" -> config.moldChiselHeadCapacity.get();
            case "ceramic/hammer_head_mold" -> config.moldHammerHeadCapacity.get();
            case "ceramic/saw_blade_mold" -> config.moldSawBladeCapacity.get();
            case "ceramic/javelin_head_mold" -> config.moldJavelinHeadCapacity.get();
            case "ceramic/sword_blade_mold" -> config.moldSwordBladeCapacity.get();
            case "ceramic/mace_head_mold" -> config.moldMaceHeadCapacity.get();
            case "ceramic/knife_blade_mold" -> config.moldKnifeBladeCapacity.get();
            case "ceramic/scythe_blade_mold" -> config.moldScytheBladeCapacity.get();
            case "ceramic/bell_mold" -> config.moldBellCapacity.get();
            default -> 0;
        };
    }

    /** When the casting menu observes the melt every tick, advance its snapshot as HeatComponent.sanitize did. */
    static void coolForPour(Level level, ItemStack source, long now)
    {
        final Charge charge = source.get(METAL);
        if (charge == null || charge.elapsed(level, now) == 0 || charge.initial() <= 0) return;
        final float current = charge.temperature(level, now, isVessel(source));
        source.set(METAL, new Charge(charge.amount(), charge.content(), current, now, charge.solids(), CalendarSystem.heatTickAt(level, now)));
    }

    static void pour(Level level, ItemStack source, ItemStack target, long now)
    {
        final Charge from = source.get(METAL);
        if (from == null || source.getCount() != 1 || source == target || target.getCount() != 1 || isVessel(source) && !VesselItem.validContents(source)) return;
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
        else source.set(METAL, Charge.at(level, remaining, heat, now, from.solids()));
        target.set(METAL, Charge.at(level, to, mixTemperature(target, previous, to, metal, 1, heat, level, now), now, solidCapacity(target)));
    }

    static void storePotteryHeat(ItemStack stack, Level level, float heat)
    {
        final long now = level instanceof ServerLevel server ? CalendarSystem.playerTicks(server) : level.getGameTime();
        stack.set(HeatComponent.TYPE, new HeatComponent(1.2f + solidCapacity(stack), heat, heat > 0 ? now : 0));
    }
}
