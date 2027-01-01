/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import net.dries007.tfc.fabric.common.component.food.FoodData;

/** Server-side calculation for one player. The port owns persistence and synchronizes the results to that player. */
@FunctionalInterface
public interface NutritionProvider
{
    /** Scores are ordered grain, fruit, vegetables, protein and dairy. Retain the newest meals first. */
    record Result(float[] scores, int retained)
    {
        public Result
        {
            if (scores.length != 5 || retained < 0) throw new IllegalArgumentException("Invalid nutrition result");
            scores = scores.clone();
            for (float score : scores)
                if (!Float.isFinite(score)) throw new IllegalArgumentException("Non-finite nutrition score");
        }
        @Override public float[] scores() { return scores.clone(); }
    }

    default boolean accepts(List<FoodData> history, FoodData food)
    {
        return SurvivalNutritionMath.accepts(history, food);
    }

    Result calculate(List<FoodData> history, int hunger, int window);
}
