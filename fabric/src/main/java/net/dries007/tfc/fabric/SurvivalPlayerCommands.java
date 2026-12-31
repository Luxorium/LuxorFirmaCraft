/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

final class SurvivalPlayerCommands
{
    static void register()
    {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(literal("tfc")
            .then(literal("player").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(argument("target", EntityArgument.player())
                    .then(literal("query")
                        .then(literal("hunger").executes(c -> query(c, "hunger")))
                        .then(literal("saturation").executes(c -> query(c, "saturation")))
                        .then(literal("water").executes(c -> query(c, "water")))
                        .then(literal("nutrition").executes(SurvivalPlayerCommands::nutrition)))
                    .then(literal("set").then(change("hunger", 0, 20, false))
                        .then(change("saturation", 0, 20, false)).then(change("water", 0, 100, false)))
                    .then(literal("add").then(change("hunger", -20, 20, true))
                        .then(change("saturation", -20, 20, true)).then(change("water", 0, 100, true)))
                    .then(literal("reset")
                        .then(literal("hunger").executes(c -> update(c, "hunger", 20, false)))
                        .then(literal("saturation").executes(c -> update(c, "saturation", 5, false)))
                        .then(literal("water").executes(c -> update(c, "water", 100, false))))))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> change(String field, int min, int max, boolean add)
    {
        return literal(field).then(argument("value", IntegerArgument.integer(min, max))
            .executes(c -> update(c, field, IntegerArgument.getInteger(c, "value"), add)));
    }

    private static int query(CommandContext<CommandSourceStack> context, String field) throws CommandSyntaxException
    {
        final ServerPlayer player = EntityArgument.getPlayer(context, "target");
        final Number value = switch (field)
        {
            case "hunger" -> player.getFoodData().getFoodLevel();
            case "saturation" -> player.getFoodData().getSaturationLevel();
            default -> Survival.thirst(player);
        };
        context.getSource().sendSuccess(() -> Component.translatable("tfc.commands.player.query_" + field, value), true);
        return 1;
    }

    private static int nutrition(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        final ServerPlayer player = EntityArgument.getPlayer(context, "target");
        final float[] values = SurvivalNutrition.scores(player);
        context.getSource().sendSuccess(() -> Component.translatable("tfc.commands.player.query_nutrition"), true);
        for (int i = 0; i < values.length; i++)
        {
            final int index = i;
            context.getSource().sendSuccess(() -> Component.literal(" - ")
                .append(Component.translatable("tfc.enum.nutrient." + SurvivalNutrition.NAMES[index]))
                .append(": " + (int) (100 * values[index]) + "%"), true);
        }
        return 1;
    }

    private static int update(CommandContext<CommandSourceStack> context, String field, int value, boolean add) throws CommandSyntaxException
    {
        final ServerPlayer player = EntityArgument.getPlayer(context, "target");
        final var food = player.getFoodData();
        switch (field)
        {
            case "hunger" -> {
                food.setFoodLevel(Math.clamp((add ? food.getFoodLevel() : 0) + value, 0, 20));
                SurvivalNutrition.updateScores(player);
            }
            case "saturation" -> food.setSaturation(Math.clamp((add ? food.getSaturationLevel() : 0) + value, 0f, 20f));
            case "water" -> Survival.hydrate(player, add ? value : value - Survival.thirst(player));
            default -> throw new IllegalArgumentException(field);
        }
        return 1;
    }
}
