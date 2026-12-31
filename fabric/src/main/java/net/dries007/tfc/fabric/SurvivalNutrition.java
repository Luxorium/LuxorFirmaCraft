/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;

final class SurvivalNutrition
{
    static final String[] NAMES = {"grain", "fruit", "vegetables", "protein", "dairy"};
    private static final int WINDOW = 80;
    private static final Identifier HEALTH = LFC.id("nutrition");
    private static final AttachmentType<List<Item>> MEALS = AttachmentRegistry.create(LFC.id("meals"),
        builder -> builder.persistent(BuiltInRegistries.ITEM.byNameCodec().listOf()).copyOnDeath());

    static void register()
    {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(Commands.literal("tfc")
            .then(Commands.literal("nutrition").executes(context -> {
                final ServerPlayer player = context.getSource().getPlayerOrException();
                final float[] scores = scores(player);
                final var text = Component.literal(String.format(Locale.ROOT, "Water %.0f%%", Survival.thirst(player)));
                for (int i = 0; i < scores.length; i++)
                {
                    text.append("  ·  ").append(Component.translatable("tfc.enum.nutrient." + NAMES[i]))
                        .append(" " + Math.round(scores[i] * 100) + "%");
                }
                context.getSource().sendSuccess(() -> text, false);
                return 1;
            }))));
    }

    static void record(ServerPlayer player, Item item)
    {
        final AttachmentTarget target = (AttachmentTarget) player;
        final List<Item> meals = target.getAttachedOrElse(MEALS, List.of());
        if (hunger(item) == 0 && !meals.isEmpty() && hunger(meals.getFirst()) == 0) return;
        final List<Item> next = new ArrayList<>();
        next.add(item);
        int total = hunger(item);
        for (Item previous : meals)
        {
            if (total >= WINDOW) break;
            next.add(previous);
            total += hunger(previous);
        }
        target.setAttached(MEALS, List.copyOf(next));
    }

    private static int hunger(Item item)
    {
        final SurvivalFood.Profile food = SurvivalFood.PROFILES.get(item);
        return food == null ? 0 : food.hunger();
    }

    private static float[] scores(ServerPlayer player)
    {
        final float[] scores = new float[NAMES.length];
        int remaining = WINDOW - Math.max(20 - player.getFoodData().getFoodLevel(), 0);
        for (Item item : ((AttachmentTarget) player).getAttachedOrElse(MEALS, List.of()))
        {
            final SurvivalFood.Profile profile = SurvivalFood.PROFILES.get(item);
            if (profile == null) continue;
            final int weight = Math.min(remaining, Math.max(profile.hunger(), 1));
            for (int i = 0; i < scores.length; i++) scores[i] += weight * profile.nutrients()[i];
            remaining = Math.max(0, remaining - profile.hunger());
            if (remaining == 0) break;
        }
        for (int i = 0; i < scores.length; i++)
        {
            final float baseline = i == 4 ? 0f : 0.5f;
            scores[i] = Math.min(1f, (scores[i] + remaining * baseline) / WINDOW);
        }
        return scores;
    }

    static void updateHealth(ServerPlayer player)
    {
        final var health = player.getAttribute(Attributes.MAX_HEALTH);
        if (health == null) return;
        if (player.isCreative() || player.isSpectator())
        {
            if (health.hasModifier(HEALTH)) health.removeModifier(HEALTH);
            return;
        }
        float average = 0;
        for (float score : scores(player)) average += score;
        average /= NAMES.length;
        final float multiplier = average < 0.4f
            ? 0.2f + 0.65f * (average / 0.4f)
            : 0.85f + 2.15f * Math.min(1, (average - 0.4f) / 0.55f);
        final AttributeModifier previous = health.getModifier(HEALTH);
        if (previous == null || previous.amount() != multiplier - 1)
        {
            health.addOrUpdateTransientModifier(new AttributeModifier(HEALTH, multiplier - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
        }
    }
}
