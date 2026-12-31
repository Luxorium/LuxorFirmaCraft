/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import net.dries007.tfc.fabric.common.component.food.FoodData;

final class SurvivalNutritionMath
{
    record Result(float[] scores, int retained) {}

    static boolean accepts(List<FoodData> records, FoodData food)
    {
        return food.hunger() > 0 || records.isEmpty() || records.getFirst().hunger() > 0;
    }

    static Result calculate(List<FoodData> records, int hunger, int window)
    {
        final float[] values = new float[5];
        long total = Math.max(20 - hunger, 0);
        int retained = records.size();
        for (int i = 0; i < records.size(); i++)
        {
            final FoodData food = records.get(i);
            final long next = total + food.hunger();
            final float weight = next <= window ? Math.max(food.hunger(), 1) : Math.max(0, window - total);
            final float[] nutrients = food.nutrients();
            for (int j = 0; j < values.length; j++) values[j] += weight * nutrients[j];
            if (next > window)
            {
                retained = i + 1;
                break;
            }
            total = next;
        }
        for (int i = 0; i < values.length; i++)
        {
            final float baseline = i == 4 ? 0f : 0.5f;
            values[i] = Math.min(1f, (values[i] + Math.max(0, window - total) * baseline) / window);
        }
        return new Result(values, retained);
    }
}
