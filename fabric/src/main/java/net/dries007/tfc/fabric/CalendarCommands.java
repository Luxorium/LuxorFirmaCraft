/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.time.Month;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.function.ToLongFunction;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.Component;

import static net.dries007.tfc.fabric.CalendarDate.*;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

final class CalendarCommands
{
    static void register()
    {
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(
            literal("tfc")
                .then(literal("calendar").executes(CalendarCommands::show))
                .then(literal("time").executes(CalendarCommands::show)
                    .then(literal("set").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(literal("dayLength")
                            .then(literal("vanilla").executes(c -> dayLength(c, 20)))
                            .then(literal("default").executes(c -> dayLength(c, CalendarSystem.DEFAULT_DAY_LENGTH)))
                            .then(literal("disabled").executes(c -> dayLength(c, 0)))
                            .then(literal("realtime").executes(c -> dayLength(c, 1440)))
                            .then(argument("minutes", IntegerArgument.integer(1, 1440))
                                .executes(c -> dayLength(c, IntegerArgument.getInteger(c, "minutes")))))
                        .then(literal("monthLength")
                            .then(literal("default").executes(c -> monthLength(c, DEFAULT_MONTH_LENGTH)))
                            .then(literal("realtime").executes(c -> monthLength(c, 30)))
                            .then(argument("days", IntegerArgument.integer(1, 1000))
                                .executes(c -> monthLength(c, IntegerArgument.getInteger(c, "days")))))
                        .then(literal("day").executes(c -> next(c, 7_200)))
                        .then(literal("noon").executes(c -> next(c, 12_000)))
                        .then(literal("night").executes(c -> next(c, 19_200)))
                        .then(literal("midnight").executes(c -> next(c, 0)))
                        .then(literal("hour").then(argument("hour", IntegerArgument.integer(0, 24))
                            .executes(c -> next(c, IntegerArgument.getInteger(c, "hour") * HOUR)))))
                    .then(literal("add").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(addUnit("years", date -> 12 * date.monthTicks()))
                        .then(addUnit("months", CalendarDate::monthTicks))
                        .then(addUnit("days", date -> DAY))
                        .then(addUnit("hours", date -> HOUR))
                        .then(argument("ticks", IntegerArgument.integer(1))
                            .executes(c -> add(c, IntegerArgument.getInteger(c, "ticks"))))))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> addUnit(String unit, ToLongFunction<CalendarDate> duration)
    {
        return literal(unit).then(argument(unit, IntegerArgument.integer(1)).executes(c ->
            add(c, IntegerArgument.getInteger(c, unit) * duration.applyAsLong(CalendarSystem.now(c.getSource().getLevel())))));
    }

    private static int show(CommandContext<CommandSourceStack> context)
    {
        final CommandSourceStack source = context.getSource();
        final CalendarDate date = CalendarSystem.now(source.getLevel());
        final int z = (int) Math.floor(source.getPosition().z());
        final Month local = date.localMonth(z);
        final String phase = switch (local.getValue() % 3)
        {
            case 0 -> "Early ";
            case 2 -> "Late ";
            default -> "";
        };
        final Component season = Component.translatableWithFallback("tfc.enum.season." + key(local), phase + switch (date.season(z))
        {
            case SPRING -> "Spring";
            case SUMMER -> "Summer";
            case FALL -> "Autumn";
            case WINTER -> "Winter";
        });
        final Component weekday = Component.translatableWithFallback("tfc.enum.day." + key(date.weekday()), date.weekday().getDisplayName(TextStyle.FULL, Locale.ENGLISH));
        final Component month = Component.translatableWithFallback("tfc.enum.month." + key(date.month()), date.month().getDisplayName(TextStyle.FULL, Locale.ENGLISH));
        final String time = String.format(Locale.ROOT, "%02d:%02d", date.hour(), date.minute());
        source.sendSuccess(() -> Component.literal(time + "  ").append(weekday).append(", ").append(month)
            .append(" " + date.day() + ", " + date.year() + "  ·  ").append(season), false);
        return 1;
    }

    private static String key(Enum<?> value)
    {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static int next(CommandContext<CommandSourceStack> context, int target)
    {
        final CalendarDate date = CalendarSystem.now(context.getSource().getLevel());
        return add(context, 1 + Math.floorMod(target - date.ticks() - 1, DAY));
    }

    private static int add(CommandContext<CommandSourceStack> context, long ticks)
    {
        final CommandSourceStack source = context.getSource();
        try
        {
            CalendarSystem.skip(source.getServer(), ticks);
        }
        catch (ArithmeticException e)
        {
            source.sendFailure(Component.literal("That time exceeds the calendar's range."));
            return 0;
        }
        source.sendSuccess(() -> Component.translatableWithFallback("tfc.commands.time.skip_forward", "Skipping forward %s ticks", ticks), true);
        return show(context);
    }

    private static int dayLength(CommandContext<CommandSourceStack> context, int minutes)
    {
        final CommandSourceStack source = context.getSource();
        CalendarSystem.setDayLength(source.getServer(), minutes);
        source.sendSuccess(() -> minutes == 0
            ? Component.translatableWithFallback("tfc.commands.time.set_day_length_disabled", "Daylight cycle has been disabled")
            : Component.translatableWithFallback("tfc.commands.time.set_day_length", "Day length has been set to %s minutes/day", minutes), true);
        return 1;
    }

    private static int monthLength(CommandContext<CommandSourceStack> context, int days)
    {
        final CommandSourceStack source = context.getSource();
        CalendarSystem.setMonthLength(source.getServer(), days);
        source.sendSuccess(() -> Component.translatableWithFallback("tfc.commands.time.set_month_length", "Month length has been set to %s days/month", days), true);
        return show(context);
    }
}
