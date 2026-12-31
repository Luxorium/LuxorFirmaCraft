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
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.clock.ClockTimeMarker;
import net.minecraft.world.clock.ClockTimeMarkers;
import net.dries007.tfc.fabric.mixin.CalendarTimeAccessor;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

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
                .then(literal("time").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(CalendarCommands::show)
                    .then(literal("set").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(literal("dayLength")
                            .then(literal("vanilla").executes(c -> dayLength(c, 20)))
                            .then(literal("default").executes(c -> dayLength(c, CalendarSystem.DEFAULT_DAY_LENGTH)))
                            .then(literal("disabled").executes(c -> dayLength(c, 0)))
                            .then(literal("realtime").executes(c -> dayLength(c, 1440)))
                            .then(argument("minutes", IntegerArgument.integer(1))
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
        // Add only previously unused vanilla branches; ordinary vanilla time
        // and weather commands retain their existing behavior in other worlds.
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            dispatcher.register(literal("tfc")
                .then(literal("weather").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                    .then(literal("enable").executes(c -> weatherEnabled(c, true)))
                    .then(literal("disable").executes(c -> weatherEnabled(c, false))))
                .then(literal("time").then(literal("set")
                    .then(literal("rain").executes(c -> weatherTime(c, true)))
                    .then(literal("clear").executes(c -> weatherTime(c, false))))));
            dispatcher.register(literal("weather")
                .then(literal("enable").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(c -> weatherEnabled(c, true)))
                .then(literal("disable").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(c -> weatherEnabled(c, false))));
            dispatcher.register(literal("time").then(literal("set")
                .then(literal("rain").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(c -> weatherTime(c, true)))
                .then(literal("clear").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(c -> weatherTime(c, false)))
                .then(literal("dayLength")
                    .then(literal("vanilla").executes(c -> dayLength(c, 20)))
                    .then(literal("default").executes(c -> dayLength(c, CalendarSystem.DEFAULT_DAY_LENGTH)))
                    .then(literal("disabled").executes(c -> dayLength(c, 0)))
                    .then(literal("realtime").executes(c -> dayLength(c, 1440)))
                    .then(argument("minutes", IntegerArgument.integer(1)).executes(c -> dayLength(c, IntegerArgument.getInteger(c, "minutes")))))
                .then(literal("monthLength")
                    .then(literal("default").executes(c -> monthLength(c, DEFAULT_MONTH_LENGTH)))
                    .then(literal("realtime").executes(c -> monthLength(c, 30)))
                    .then(argument("days", IntegerArgument.integer(1, 1000)).executes(c -> monthLength(c, IntegerArgument.getInteger(c, "days")))))
                .then(literal("hour").then(argument("hour", IntegerArgument.integer(0, 24)).executes(c -> next(c, IntegerArgument.getInteger(c, "hour") * HOUR))))
                .then(literal("day").executes(c -> marker(c, 7200, ClockTimeMarkers.DAY)))
                .then(literal("noon").executes(c -> marker(c, 12000, ClockTimeMarkers.NOON)))
                .then(literal("night").executes(c -> marker(c, 19200, ClockTimeMarkers.NIGHT)))
                .then(literal("midnight").executes(c -> marker(c, 0, ClockTimeMarkers.MIDNIGHT))))
                .then(literal("add")
                    .then(addUnit("years", date -> 12 * date.monthTicks()))
                    .then(addUnit("months", CalendarDate::monthTicks))
                    .then(addUnit("days", date -> DAY))
                    .then(addUnit("hours", date -> HOUR))));
        });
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

    private static int marker(CommandContext<CommandSourceStack> context, int target, ResourceKey<ClockTimeMarker> marker) throws CommandSyntaxException
    {
        final CommandSourceStack source = context.getSource();
        if (CalendarSystem.managesClock(source.getServer())) return next(context, target);
        final var clock = source.getLevel().dimensionType().defaultClock().orElse(null);
        if (clock == null)
        {
            source.sendFailure(Component.literal("This dimension has no default clock."));
            return 0;
        }
        return CalendarTimeAccessor.tfc$setTimeMarker(source, clock, marker);
    }

    private static int next(CommandContext<CommandSourceStack> context, int target)
    {
        final CalendarDate date = CalendarSystem.now(context.getSource().getLevel());
        return add(context, 1 + Math.floorMod((long) target - Math.floorMod(date.ticks(), DAY) - 1, DAY));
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
        try { CalendarSystem.setMonthLength(source.getServer(), days); }
        catch (ArithmeticException e) { source.sendFailure(Component.literal("That month length exceeds the calendar's range.")); return 0; }
        source.sendSuccess(() -> Component.translatableWithFallback("tfc.commands.time.set_month_length", "Month length has been set to %s days/month", days), true);
        return show(context);
    }

    private static int weatherEnabled(CommandContext<CommandSourceStack> context, boolean enabled)
    {
        var source = context.getSource();
        SurvivalWeather.setEnabled(source.getLevel(), enabled);
        source.sendSuccess(() -> Component.translatable("tfc.commands.weather_enabled." + enabled), true);
        return 1;
    }

    private static int weatherTime(CommandContext<CommandSourceStack> context, boolean rain)
    {
        var source = context.getSource();
        var level = source.getLevel();
        if (!SurvivalWeather.managed(level))
        {
            source.sendFailure(Component.literal("This dimension does not use TFC weather."));
            return 0;
        }
        CalendarDate date = CalendarSystem.now(level);
        var pos = net.minecraft.core.BlockPos.containing(source.getPosition());
        float rainfall = SurvivalWeather.rainfall(level, pos, date.ticks(), date.daysInMonth());
        for (int delta = 0; delta < 400_000; delta += HOUR)
        {
            final long tick;
            try { tick = Math.addExact(date.ticks(), delta); }
            catch (ArithmeticException e) { source.sendFailure(Component.literal("That time exceeds the calendar's range.")); return 0; }
            if (SurvivalWeather.precipitating(SurvivalWeather.rain(level.getSeed(), tick), rainfall) == rain) return add(context, delta);
        }
        return 1;
    }
}
