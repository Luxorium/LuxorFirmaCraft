/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;

final class SurvivalFreshness
{
    private static float preserved() { return FoodDecayConfig.current().get(4); }
    private static long initialDate(long now, long date)
    {
        return date == -2 || date == -3 ? SurvivalFood.rounded(now) : date == -1 ? now : date;
    }
    private static double effectiveAge(long now, SurvivalFood food, long date)
    {
        return food.effectiveAge(now, date, preserved());
    }
    static ItemStack copyAge(long now, ItemStack input, ItemStack output)
    {
        final SurvivalFood.Profile before = SurvivalFood.profile(input), after = SurvivalFood.profile(output);
        if (before == null || after == null) return output;
        final SurvivalFood source = input.get(SurvivalFood.TYPE);
        final SurvivalFood existing = output.get(SurvivalFood.TYPE);
        if (source == null || existing == null) return output;
        final List<net.minecraft.resources.Identifier> traits = new ArrayList<>(existing.traits());
        traits.addAll(source.traits());
        final SurvivalFood copied = new SurvivalFood(existing.creationDate(), existing.sealedAt(), traits, existing.food(), existing.sealedModifier());
        if (source.remaining(before, now) <= 0)
        {
            output.set(SurvivalFood.TYPE, copied.withDate(SurvivalFood.ROTTEN, -1));
            return output;
        }
        boolean sealed = source.sealedAt() >= 0 || existing.sealedAt() >= 0;
        if (copied.hasUnknownTraits())
        {
            boolean sourceSealed = source.sealedAt() >= 0;
            output.set(SurvivalFood.TYPE, new SurvivalFood(source.creationDate(), sourceSealed ? source.sealedAt() : existing.sealedAt(),
                traits, existing.food(), sourceSealed ? source.sealedModifier() : existing.sealedModifier()));
            return output;
        }
        float from = source.decay(before), to = copied.decay(after);
        long start = initialDate(now, source.creationDate());
        double age = effectiveAge(now, source, start);
        float fromLifetime = from == 0 ? Float.POSITIVE_INFINITY : 1f / from;
        float toLifetime = to == 0 ? Float.POSITIVE_INFINITY : 1f / to;
        float ratio = toLifetime / fromLifetime;
        long created = SurvivalFood.rounded((long) ((1d - ratio) * now + ratio * (now - age)));
        output.set(SurvivalFood.TYPE, new SurvivalFood(created, sealed ? now : -1, traits, existing.food(),
            sealed ? java.util.Optional.of(preserved()) : java.util.Optional.empty()));
        return output;
    }
    static ItemStack copyAgeFromAll(long now, List<ItemStack> inputs, ItemStack output)
    {
        final SurvivalFood.Profile after = SurvivalFood.profile(output);
        if (after == null) return output;
        final SurvivalFood target = output.get(SurvivalFood.TYPE);
        if (target == null) return output;
        double totalLifetime = 0;
        long oldest = Long.MAX_VALUE;
        int count = 0;
        boolean unknown = target.hasUnknownTraits();
        for (ItemStack stack : inputs)
        {
            final SurvivalFood.Profile profile = SurvivalFood.profile(stack);
            if (profile == null) continue;
            final SurvivalFood food = stack.get(SurvivalFood.TYPE);
            if (food == null) continue;
            if (food.remaining(profile, now) <= 0)
            {
                output.set(SurvivalFood.TYPE, target.withDate(SurvivalFood.ROTTEN, -1));
                return output;
            }
            unknown |= food.hasUnknownTraits();
            final long start = initialDate(now, food.creationDate());
            final float factor = food.sealedAt() >= 0 ? preserved() : 1f;
            final long actual = food.sealedAt() < 0 ? start : (long) food.underlyingCreation(start);
            oldest = Math.min(oldest, actual);
            final float decay = food.decay(profile);
            totalLifetime += decay <= 0 || factor == 0 ? Double.POSITIVE_INFINITY : 1d / (decay * factor);
            count++;
        }
        if (count > 0)
        {
            if (unknown)
            {
                output.set(SurvivalFood.TYPE, target.withDate(oldest, target.sealedAt() >= 0 ? now : -1));
                return output;
            }
            final float decay = target.decay(after);
            final float factor = target.sealedAt() >= 0 ? preserved() : 1f;
            final double targetLifetime = decay <= 0 || factor == 0 ? Double.POSITIVE_INFINITY : 1d / (decay * factor);
            final double ratio = count * targetLifetime / totalLifetime;
            final long actual = (long) ((1d - ratio) * now + ratio * oldest);
            final long virtual = target.sealedAt() >= 0 ? (long) (now - ((double) now - actual) * factor) : actual;
            output.set(SurvivalFood.TYPE, new SurvivalFood(virtual, target.sealedAt() >= 0 ? now : -1, target.traits(), target.food(),
                target.sealedAt() >= 0 ? java.util.Optional.of(preserved()) : java.util.Optional.empty()));
        }
        return output;
    }
    private SurvivalFreshness() {}
}
