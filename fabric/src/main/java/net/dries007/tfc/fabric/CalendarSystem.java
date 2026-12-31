/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.clock.ClockInstance;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;

import static net.dries007.tfc.fabric.CalendarDate.*;

public final class CalendarSystem
{
    static final int DEFAULT_DAY_LENGTH = 24;

    // The native overworld clock counts from 06:00. TFC starts on June 1.
    private static final State INITIAL = new State(DEFAULT_MONTH_LENGTH, 5L * DEFAULT_MONTH_LENGTH * DAY + 6 * HOUR, 0, false, -1);
    private static final AttachmentType<State> CALENDAR = AttachmentRegistry.createPersistent(LFC.id("calendar"), State.CODEC);

    public static void register()
    {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (!target(server).hasAttached(CALENDAR))
            {
                target(server).setAttached(CALENDAR, INITIAL);
                server.clockManager().setRate(clock(server), 20f / DEFAULT_DAY_LENGTH);
            }
        });
        ServerTickEvents.START_SERVER_TICK.register(CalendarSystem::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (state(server).pausedWhenEmpty)
            {
                pauseWhenEmpty(server, state(server), false);
            }
        });
        CalendarCommands.register();
    }

    public static CalendarDate now(ServerLevel level)
    {
        final MinecraftServer server = level.getServer();
        final State state = state(server);
        return new CalendarDate(server.overworld().getOverworldClockTime() + state.offset, state.daysInMonth);
    }

    /** Elapsed player time for decay and other timers, independent of calendar resizing. */
    public static long playerTicks(ServerLevel level)
    {
        return state(level.getServer()).playerTicks;
    }

    private static AttachmentTarget target(MinecraftServer server)
    {
        return (AttachmentTarget) server.overworld();
    }

    private static State state(MinecraftServer server)
    {
        return target(server).getAttachedOrElse(CALENDAR, INITIAL);
    }

    private static Holder<WorldClock> clock(MinecraftServer server)
    {
        return server.registryAccess().getOrThrow(WorldClocks.OVERWORLD);
    }

    private static void tick(MinecraftServer server)
    {
        final State state = state(server);
        final boolean empty = server.getPlayerCount() == 0;
        final ClockInstance clock = server.clockManager().getInstance(clock(server));
        if (empty && !state.pausedWhenEmpty && !clock.isPaused())
        {
            pauseWhenEmpty(server, state, true);
        }
        else if (!empty)
        {
            if (state.pausedWhenEmpty)
            {
                pauseWhenEmpty(server, state, false);
            }
            if (server.tickRateManager().runsNormally())
            {
                // Sleeping advances the native clock directly. Count the skipped night for timers too.
                final long delta = clock.totalTicks() - state.previousClock;
                final long elapsed = state.previousClock >= 0 && delta > Math.ceil(clock.rate()) && !clock.isPaused()
                    ? Math.round(delta / (double) clock.rate()) : 1;
                target(server).setAttached(CALENDAR, new State(state.daysInMonth, state.offset, state.playerTicks + elapsed, false, clock.totalTicks()));
            }
        }
    }

    private static void pauseWhenEmpty(MinecraftServer server, State state, boolean pause)
    {
        server.clockManager().setPaused(clock(server), pause);
        target(server).setAttached(CALENDAR, new State(state.daysInMonth, state.offset, state.playerTicks, pause, -1));
    }

    static void setDayLength(MinecraftServer server, int minutes)
    {
        final State state = state(server);
        if (minutes > 0)
        {
            server.clockManager().setRate(clock(server), 20f / minutes);
        }
        server.clockManager().setPaused(clock(server), minutes == 0);
        target(server).setAttached(CALENDAR, new State(state.daysInMonth, state.offset, state.playerTicks, false, -1));
    }

    static void setMonthLength(MinecraftServer server, int days)
    {
        final State state = state(server);
        final CalendarDate date = now(server.overworld());
        final long offset = state.offset + date.withMonthLength(days).ticks() - date.ticks();
        target(server).setAttached(CALENDAR, new State(days, offset, state.playerTicks, state.pausedWhenEmpty, state.previousClock));
    }

    static void skip(MinecraftServer server, long ticks)
    {
        final State state = state(server);
        final Holder<WorldClock> clock = clock(server);
        final ClockInstance instance = server.clockManager().getInstance(clock);
        final long elapsed = instance.isPaused() && !state.pausedWhenEmpty ? 0 : Math.round(ticks / (double) instance.rate());
        final long playerTicks = Math.addExact(state.playerTicks, elapsed);
        final long targetTime = Math.addExact(instance.totalTicks(), ticks);
        Math.addExact(targetTime, state.offset);
        server.clockManager().setTotalTicks(clock, targetTime);
        target(server).setAttached(CALENDAR, new State(state.daysInMonth, state.offset, playerTicks, state.pausedWhenEmpty, targetTime));
    }

    private record State(int daysInMonth, long offset, long playerTicks, boolean pausedWhenEmpty, long previousClock)
    {
        static final Codec<State> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.intRange(1, 1000).fieldOf("days_in_month").forGetter(State::daysInMonth),
            Codec.LONG.fieldOf("offset").forGetter(State::offset),
            Codec.LONG.fieldOf("player_ticks").forGetter(State::playerTicks),
            Codec.BOOL.fieldOf("paused_when_empty").forGetter(State::pausedWhenEmpty),
            Codec.LONG.optionalFieldOf("previous_clock", -1L).forGetter(State::previousClock)
        ).apply(instance, State::new));
    }
}
