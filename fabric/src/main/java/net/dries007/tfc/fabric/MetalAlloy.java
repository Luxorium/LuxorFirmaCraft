/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.HashMap;
import java.util.HashSet;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import java.util.Map;
import java.util.Objects;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** A vessel's metal composition. Amounts are measured in mB and partial pours retain fractional ratios. */
public final class MetalAlloy
{
    private static final int LIMIT = Integer.MAX_VALUE - 2;
    private static final double EPSILON = 1d / (LIMIT + 2);
    private record State(int amount, Map<String, Double> content) {}

    public static final Codec<MetalAlloy> CODEC = RecordCodecBuilder.<State>create(i -> i.group(
        Codec.intRange(0, LIMIT).fieldOf("amount").forGetter(State::amount),
        Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).fieldOf("content").forGetter(State::content)
    ).apply(i, State::new)).comapFlatMap(state -> {
        try
        {
            return DataResult.success(new MetalAlloy(state.amount, state.content));
        }
        catch (IllegalArgumentException e)
        {
            return DataResult.error(e::getMessage);
        }
    }, alloy -> new State(alloy.amount, alloy.content()));

    private int amount;
    private final Map<String, Double> content;

    public MetalAlloy()
    {
        this(0, Map.of());
    }

    public MetalAlloy(int amount, Map<String, Double> content)
    {
        this.amount = amount;
        if (amount < 0 || amount > LIMIT || (amount == 0) != content.isEmpty()
            || content.entrySet().stream().anyMatch(e -> fluidId(e.getKey()) == null || !Double.isFinite(e.getValue()) || e.getValue() <= 0)
            || Math.abs(content.values().stream().mapToDouble(Double::doubleValue).sum() - amount) > Math.max(1e-6, amount * 1e-12))
        {
            throw new IllegalArgumentException("Invalid metal alloy composition");
        }
        this.content = new HashMap<>();
        for (var entry : content.entrySet()) this.content.merge(fluidKey(fluidId(entry.getKey())), entry.getValue(), Double::sum);
    }

    /** Preserve existing short TFC keys; other fluid namespaces use their full registry ID. */
    static Identifier fluidId(String name)
    {
        if (name == null || name.isEmpty()) return null;
        return Identifier.tryParse(name.indexOf(':') >= 0 ? name : "tfc:metal/" + name);
    }

    static String fluidKey(Identifier id)
    {
        return id.getNamespace().equals("tfc") && id.getPath().startsWith("metal/")
            ? id.getPath().substring("metal/".length()) : id.toString();
    }

    public MetalAlloy copy()
    {
        return new MetalAlloy(amount, content);
    }

    public int amount()
    {
        return amount;
    }

    public Map<String, Double> content()
    {
        return Map.copyOf(content);
    }

    public int fill(String metal, int quantity, int capacity)
    {
        if (capacity <= amount || quantity <= 0 || !Metals.exists(metal)) return 0;
        final int added = Math.min(quantity, Math.min(capacity, LIMIT) - amount);
        if (added > 0)
        {
            content.merge(metal, (double) added, Double::sum);
            amount += added;
        }
        return added;
    }

    public int drain(int quantity)
    {
        if (quantity <= 0 || amount == 0) return 0;
        final int removed = Math.min(quantity, amount);
        if (removed == amount)
        {
            content.clear();
        }
        else
        {
            content.replaceAll((metal, units) -> units * (amount - removed) / amount);
        }
        amount -= removed;
        return removed;
    }

    public String result(Level level)
    {
        if (content.isEmpty()) return "";
        if (content.size() == 1) return content.keySet().iterator().next();
        if (level instanceof ServerLevel server)
        {
            return server.recipeAccess().getRecipeFor(AlloyRecipe.TYPE, new AlloyRecipe.Input(this), server)
                .map(holder -> metalName(holder.value().result())).orElse("unknown");
        }
        for (AlloyRecipe recipe : MetallurgyRecipes.alloys())
            if (matches(recipe)) return metalName(recipe.result());
        return "unknown";
    }

    private static String metalName(Identifier fluid)
    {
        return fluidKey(fluid);
    }

    boolean matches(AlloyRecipe recipe)
    {
        final String result = metalName(recipe.result());
        // Upstream removes pre-existing result metal before evaluating its ingredients.
        final double total = content.entrySet().stream().filter(e -> !e.getKey().equals(result))
            .mapToDouble(Map.Entry::getValue).sum();
        final Map<String, Double> filtered = new HashMap<>();
        content.forEach((metal, units) -> {
            if (!metal.equals(result) && units > total * EPSILON) filtered.put(metal, units);
        });
        final var unmatched = new HashSet<>(filtered.keySet());
        for (AlloyRecipe.Range range : recipe.contents())
        {
            final String metal = metalName(range.fluid());
            final Double quantity = filtered.get(metal);
            if (quantity == null) return false;
            final double fraction = quantity / total;
            if (fraction < range.min() - EPSILON || fraction > range.max() + EPSILON) return false;
            unmatched.remove(metal);
        }
        return unmatched.isEmpty();
    }

    @Override
    public boolean equals(Object obj)
    {
        return obj instanceof MetalAlloy other && amount == other.amount && content.equals(other.content);
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(amount, content);
    }
}
