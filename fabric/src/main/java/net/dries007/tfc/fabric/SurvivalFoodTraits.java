/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

final class SurvivalFoodTraits
{
    static ItemStack change(long now, ItemStack stack, Identifier trait, boolean apply)
    {
        final float modifier = SurvivalFood.traitModifier(trait);
        if (Float.isNaN(modifier)) return stack;
        final SurvivalFood.Profile profile = SurvivalFood.profile(stack);
        final SurvivalFood food = stack.get(SurvivalFood.TYPE);
        if (profile == null || food == null || food.traits().contains(trait) == apply) return stack;
        if (apply && food.remaining(profile, now) <= 0) return stack;
        final List<Identifier> traits = new ArrayList<>(food.traits());
        if (apply) traits.add(trait);
        else traits.remove(trait);
        final long date;
        if (food.creationDate() == SurvivalFood.ROTTEN)
        {
            date = SurvivalFood.ROTTEN;
        }
        else if (apply && modifier == 0)
        {
            date = food.creationDate() == -1 || food.creationDate() == -2 || food.creationDate() == -3
                ? SurvivalFood.rounded(now) : food.creationDate();
        }
        else
        {
            final long start = food.creationDate() == -1 || food.creationDate() == -2 || food.creationDate() == -3
                ? SurvivalFood.rounded(now) : food.creationDate();
            final double age = food.effectiveAge(now, start, FoodDecayConfig.current().get(4));
            final double ratio = apply ? 1d / modifier : modifier;
            date = (long) (now - age * ratio);
        }
        stack.set(SurvivalFood.TYPE, new SurvivalFood(date, food.sealedAt() >= 0 ? now : -1, traits, food.food(),
            food.sealedAt() >= 0 ? java.util.Optional.of(FoodDecayConfig.current().get(4)) : java.util.Optional.empty()));
        return stack;
    }
}
