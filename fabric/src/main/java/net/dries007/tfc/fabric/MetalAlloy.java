/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.HashMap;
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
        this.content = new HashMap<>(content);
        this.amount = amount;
        if (amount < 0 || amount > LIMIT || (amount == 0) != content.isEmpty()
            || content.entrySet().stream().anyMatch(e -> !Metals.exists(e.getKey()) || !Double.isFinite(e.getValue()) || e.getValue() <= 0)
            || Math.abs(content.values().stream().mapToDouble(Double::doubleValue).sum() - amount) > Math.max(1e-6, amount * 1e-12))
        {
            throw new IllegalArgumentException("Invalid metal alloy composition");
        }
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

    public String result()
    {
        if (content.isEmpty()) return "";
        if (content.size() == 1) return content.keySet().iterator().next();
        for (Metals.Alloy alloy : Metals.alloys())
        {
            if (matches(alloy)) return alloy.result();
        }
        return "unknown";
    }

    private boolean matches(Metals.Alloy alloy)
    {
        if (!content.keySet().containsAll(alloy.ingredients().keySet())) return false;
        // Like TFC's FluidAlloy, ignore any pre-mixed result when checking fresh ingredients.
        final double total = content.entrySet().stream().filter(e -> !e.getKey().equals(alloy.result()))
            .mapToDouble(Map.Entry::getValue).sum();
        int matched = 0;
        for (var entry : content.entrySet())
        {
            if (entry.getKey().equals(alloy.result()) || entry.getValue() <= total * EPSILON) continue;
            final Metals.Ratio range = alloy.ingredients().get(entry.getKey());
            final double fraction = entry.getValue() / total;
            if (range == null || fraction < range.min() - EPSILON || fraction > range.max() + EPSILON) return false;
            matched++;
        }
        return matched == alloy.ingredients().size();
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
