/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.player.Player;

import net.dries007.tfc.fabric.common.component.food.FoodData;
import net.dries007.tfc.fabric.config.SurvivalConfig;

final class SurvivalNutrition
{
    static final String[] NAMES = {"grain", "fruit", "vegetables", "protein", "dairy"};
    private static final Identifier HEALTH = LFC.id("nutrition");
    private static final AttachmentType<List<Item>> LEGACY_MEALS = AttachmentRegistry.create(LFC.id("meals"),
        builder -> builder.persistent(BuiltInRegistries.ITEM.byNameCodec().listOf()));
    private static final AttachmentType<List<FoodData>> MEALS = AttachmentRegistry.create(LFC.id("meal_snapshots"),
        builder -> builder.persistent(FoodData.LIST_CODEC));
    private static final AttachmentType<float[]> SCORES = AttachmentRegistry.create(LFC.id("nutrition_scores"),
        builder -> builder.syncWith(FoodData.NUTRITION_STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

    private static final AttachmentType<NutritionProvider> PROVIDER = AttachmentRegistry.create(LFC.id("nutrition_provider"));
    private static final NutritionProvider STANDARD = (history, hunger, window) -> {
        final var result = SurvivalNutritionMath.calculate(history, hunger, window);
        return new NutritionProvider.Result(result.scores(), result.retained());
    };

    private static NutritionProvider provider(ServerPlayer player)
    {
        final AttachmentTarget target = (AttachmentTarget) player;
        NutritionProvider selected = target.getAttached(PROVIDER);
        if (selected == null)
        {
            selected = TFCEvents.NUTRITION_DATA.invoker().select(player, STANDARD);
            target.setAttached(PROVIDER, selected);
        }
        return selected;
    }

    // FoodData's data-generation helpers mutate the original array. Add-ons get detached snapshots.
    private static FoodData snapshot(FoodData meal)
    {
        return new FoodData(meal.hunger(), meal.water(), meal.saturation(), meal.intoxication(), meal.nutrients(), meal.decayModifier());
    }

    private static List<FoodData> history(NutritionProvider provider, List<FoodData> meals)
    {
        return provider == STANDARD ? meals : meals.stream().map(SurvivalNutrition::snapshot).toList();
    }

    static void register()
    {
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            Survival.copyForRespawn(oldPlayer, newPlayer, alive);
            OreChisel.copyForRespawn(oldPlayer, newPlayer, alive);
            if (alive || SurvivalConfig.get().keepNutritionAfterDeath())
            {
                ((AttachmentTarget) newPlayer).setAttached(MEALS, List.copyOf(meals((AttachmentTarget) oldPlayer)));
            }
            else
            {
                ((AttachmentTarget) newPlayer).setAttached(MEALS, List.of());
            }
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> Survival.refreshPlayer(newPlayer));
        ServerPlayerEvents.JOIN.register(Survival::refreshPlayer);
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, oldLevel, newLevel) -> Survival.refreshPlayer(player));
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("tfc")
            .then(Commands.literal("nutrition").executes(context -> {
                final ServerPlayer player = context.getSource().getPlayerOrException();
                final float[] scores = scores(player);
                final var text = Component.translatable("block.tfc.fluid.river_water").append(String.format(Locale.ROOT, " %.0f%%", Survival.thirst(player)));
                for (int i = 0; i < scores.length; i++)
                {
                    text.append("  ·  ").append(Component.translatable("tfc.enum.nutrient." + NAMES[i]))
                        .append(" " + Math.round(scores[i] * 100) + "%");
                }
                context.getSource().sendSuccess(() -> text, false);
                return 1;
            }))));
    }

    static void importMeals(AttachmentTarget target, List<FoodData> meals)
    {
        if (!target.hasAttached(MEALS) && !target.hasAttached(LEGACY_MEALS))
            target.setAttached(MEALS, List.copyOf(meals));
    }

    static void record(ServerPlayer player, FoodData food)
    {
        final AttachmentTarget target = (AttachmentTarget) player;
        final List<FoodData> meals = meals(target);
        final NutritionProvider provider = provider(player);
        if (!provider.accepts(history(provider, meals), provider == STANDARD ? food : snapshot(food))) return;
        final List<FoodData> next = new ArrayList<>();
        next.add(food);
        next.addAll(meals);
        target.setAttached(MEALS, List.copyOf(next));
        updateScores(player);
    }

    private static List<FoodData> meals(AttachmentTarget target)
    {
        List<FoodData> meals = target.getAttached(MEALS);
        if (meals == null)
        {
            final List<FoodData> imported = new ArrayList<>();
            for (Item item : target.getAttachedOrElse(LEGACY_MEALS, List.of()))
            {
                final SurvivalFood.Profile profile = SurvivalFood.PROFILES.get(item);
                if (profile != null) imported.add(profile.food());
            }
            meals = List.copyOf(imported);
            target.setAttached(MEALS, meals);
        }
        return meals;
    }

    static float[] scores(Player player)
    {
        final float[] scores = ((AttachmentTarget) player).getAttached(SCORES);
        return scores == null ? new float[]{0.5f, 0.5f, 0.5f, 0.5f, 0f} : scores.clone();
    }

    static void updateScores(ServerPlayer player)
    {
        final AttachmentTarget target = (AttachmentTarget) player;
        final List<FoodData> records = meals(target);
        final NutritionProvider provider = provider(player);
        final var calculation = provider.calculate(history(provider, records),
            player.getFoodData().getFoodLevel(), SurvivalConfig.get().nutritionWindow());
        if (calculation.retained() < records.size())
            target.setAttached(MEALS, List.copyOf(records.subList(0, calculation.retained())));
        final float[] values = calculation.scores();
        if (!Arrays.equals(values, target.getAttached(SCORES))) target.setAttached(SCORES, values);
    }

    static float healthMultiplier(Player player)
    {
        float average = 0;
        for (float score : scores(player)) average += score;
        average /= NAMES.length;
        final SurvivalConfig config = SurvivalConfig.get();
        return average < 0.4f
            ? config.minimumHealth() + (config.defaultHealth() - config.minimumHealth()) * (average / 0.4f)
            : config.defaultHealth() + (config.maximumHealth() - config.defaultHealth()) * Math.min(1, (average - 0.4f) / 0.55f);
    }

    static void updateHealth(ServerPlayer player)
    {
        updateScores(player);
        // Clear modifiers left by earlier versions of the port.
        final var health = player.getAttribute(Attributes.MAX_HEALTH);
        if (health != null && health.hasModifier(HEALTH)) health.removeModifier(HEALTH);
    }
}
