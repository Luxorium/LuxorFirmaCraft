/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.clock.ClockInstance;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.level.Level;
import net.dries007.tfc.fabric.config.SurvivalConfig;

import static net.dries007.tfc.fabric.CalendarDate.*;

public final class CalendarSystem
{
    static final int DEFAULT_DAY_LENGTH = 24;
    private static final CalendarProjection CLIENT_PROJECTION = new CalendarProjection();

    // The native overworld clock counts from 06:00. TFC starts on June 1.
    private static final State INITIAL = new State(DEFAULT_MONTH_LENGTH, 5L * DEFAULT_MONTH_LENGTH * DAY + 6 * HOUR, 0, false, -1);
    private static final AttachmentType<State> CALENDAR = AttachmentRegistry.createPersistent(LFC.id("calendar"), State.CODEC);
    private static final AttachmentType<Snapshot> DISPLAY = AttachmentRegistry.create(LFC.id("calendar_display"),
        builder -> builder.syncWith(Snapshot.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

    public static void register()
    {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            if (!target(server).hasAttached(CALENDAR))
            {
                (managesClock(server) ? LegacyCalendar.read(server.getWorldPath(LevelResource.ROOT)) : Optional.<LegacyCalendar>empty()).ifPresentOrElse(saved -> {
                    final var nativeClock = server.clockManager().getInstance(clock(server));
                    final long ticks = nativeClock.totalTicks();
                    final long offset = Math.subtractExact(saved.calendarTicks(), ticks);
                    nativeClock.loadFrom(saved.clock(ticks));
                    server.clockManager().setDirty();
                    target(server).setAttached(CALENDAR, new State(saved.days(), offset, saved.playerTicks(), false, ticks));
                    // TFC 1.21.1 forced vanilla daylight off while advancing its own calendar.
                    if (saved.rate() > 0 && !server.getGameRules().get(GameRules.ADVANCE_TIME)
                        && server.overworld().getChunkSource().getGenerator() instanceof TFCChunkGenerator
                        && LegacyCalendar.hasLegacyWorldTracker(server.getWorldPath(LevelResource.ROOT)))
                    {
                        server.getGameRules().set(GameRules.ADVANCE_TIME, true, server);
                        LFC.LOGGER.info("Enabled native time advancement while importing the running TFC 1.21.1 calendar");
                    }
                }, () -> {
                    final SurvivalConfig config = SurvivalConfig.get();
                    final State initial = new State(config.defaultMonthLength(),
                        (long) config.defaultCalendarStartDay() * DAY + 6L * HOUR, 0, false, -1);
                    target(server).setAttached(CALENDAR, initial);
                    if (managesClock(server)) server.clockManager().setRate(clock(server), 20f / config.defaultCalendarDayLength());
                });
            }
        });
        ServerTickEvents.START_SERVER_TICK.register(CalendarSystem::tick);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 20 == 0) sync(server);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sync(handler.player, server, true));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> sync(newPlayer, newPlayer.level().getServer(), true));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, oldLevel, newLevel) -> sync(player, newLevel.getServer(), true));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (server.overworld() != null && state(server).pausedWhenEmpty)
            {
                pauseWhenEmpty(server, state(server), false);
            }
        });
        CalendarCommands.register();
    }

    public static boolean managesClock(MinecraftServer server)
    {
        return server.overworld().getChunkSource().getGenerator() instanceof TFCChunkGenerator;
    }

    public static CalendarDate now(ServerLevel level)
    {
        final MinecraftServer server = level.getServer();
        final State state = state(server);
        return new CalendarDate(server.overworld().getOverworldClockTime() + state.offset, state.daysInMonth);
    }

    /** Latest server calendar fields, synchronized to the owning client. */
    public static Optional<Snapshot> snapshot(Player player)
    {
        final Snapshot current = ((AttachmentTarget) player).getAttached(DISPLAY);
        return Optional.ofNullable(player.level().isClientSide() ? CLIENT_PROJECTION.read(player, current) : current);
    }

    static void tickClient(Player player, boolean running)
    {
        if (player == null) CLIENT_PROJECTION.clear();
        else CLIENT_PROJECTION.tick(player, ((AttachmentTarget) player).getAttached(DISPLAY), running);
    }

    static void resetClient() { CLIENT_PROJECTION.clear(); }

    /** Pair a game tick with the elapsed clock used for item heat. A client joining
     *  a world can receive its first item stacks before the calendar arrives. */
    static long heatTickAt(Level level, long gameTick)
    {
        final long current = level instanceof ServerLevel server ? playerTicks(server) : CLIENT_PROJECTION.projectedTicks();
        return current == Long.MIN_VALUE ? current : current + (gameTick - level.getGameTime());
    }

    /** Client date interpolated from the synchronized native overworld clock. */
    public static Optional<CalendarDate> clientDate(Player player)
    {
        return snapshot(player).map(snapshot -> new CalendarDate(
            player.level().getOverworldClockTime() + snapshot.offset(), snapshot.daysInMonth()));
    }

    public static boolean sleepAllowed(Player player, BedRule rule)
    {
        final Level level = player.level();
        if (level.dimension() != Level.OVERWORLD || rule.canSleep() != BedRule.Rule.WHEN_DARK) return rule.canSleep(level);
        if (level instanceof ServerLevel server)
        {
            if (!(server.getChunkSource().getGenerator() instanceof TFCChunkGenerator)) return rule.canSleep(level);
            return CalendarDate.isSleepTime(now(server).ticks());
        }
        final Optional<Snapshot> snapshot = snapshot(player);
        return snapshot.isPresent() && snapshot.get().tfcCalendar()
            ? clientDate(player).map(date -> CalendarDate.isSleepTime(date.ticks())).orElseGet(() -> rule.canSleep(level))
            : rule.canSleep(level);
    }

    /** Advances a finished overworld sleep once, at the native wake marker. */
    public static boolean finishSleep(ServerLevel level)
    {
        if (level.dimension() != Level.OVERWORLD || !(level.getChunkSource().getGenerator() instanceof TFCChunkGenerator)) return false;
        final MinecraftServer server = level.getServer();
        final ClockInstance instance = server.clockManager().getInstance(clock(server));
        final long current = now(level).ticks();
        final long skipped = CalendarDate.ticksUntilWake(current);
        final long fixedTicks = instance.isPaused() || instance.rate() == 0 ? 0 : CalendarMath.scale(skipped, instance.rate(), false);
        skip(server, skipped);
        Survival.sleepExhaustion(level, fixedTicks);
        return true;
    }

    private static void sync(MinecraftServer server)
    {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) sync(player, server, false);
    }

    private static void sync(ServerPlayer player, MinecraftServer server, boolean force)
    {
        final State state = state(server);
        final Snapshot snapshot = new Snapshot(state.daysInMonth, state.offset, state.playerTicks,
            server.overworld().getChunkSource().getGenerator() instanceof TFCChunkGenerator);
        final AttachmentTarget target = (AttachmentTarget) player;
        CalendarDelivery.update(target.getAttached(DISPLAY), snapshot, force,
            () -> target.removeAttached(DISPLAY), next -> target.setAttached(DISPLAY, next));
    }

    public record Snapshot(int daysInMonth, long offset, long playerTicks, boolean tfcCalendar)
    {
        public Snapshot
        {
            if (daysInMonth < 1 || daysInMonth > 1000) throw new IllegalArgumentException("Invalid calendar month length: " + daysInMonth);
        }

        private static final StreamCodec<io.netty.buffer.ByteBuf, Snapshot> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Snapshot::daysInMonth,
            ByteBufCodecs.VAR_LONG, Snapshot::offset,
            ByteBufCodecs.VAR_LONG, Snapshot::playerTicks,
            ByteBufCodecs.BOOL, Snapshot::tfcCalendar,
            Snapshot::new);
    }

    private static long pastTicks;
    /** Runs work that should have happened earlier, such as a barrel finishing while its chunk was unloaded. Server thread only. */
    static <T> T inPast(long ticks, java.util.function.Supplier<T> action)
    {
        final long before = pastTicks;
        pastTicks = before + Math.max(0, ticks);
        try { return action.get(); }
        finally { pastTicks = before; }
    }
    /** Elapsed player time for decay and other timers, independent of calendar resizing. */
    public static long playerTicks(ServerLevel level)
    {
        return state(level.getServer()).playerTicks - pastTicks;
    }

    /** Convert a timer saved by earlier Fabric builds in editable calendar units, once on first use.
     *  Negative ages are reserved for explicitly delayed starts, such as manatee algae growth. */
    static long importCalendarTimer(ServerLevel level, long stamp, long minimumAge, long maximumAge)
    {
        final long calendar = now(level).ticks();
        long age = calendar - stamp;
        if (calendar >= stamp && age < 0) age = Long.MAX_VALUE;
        if (calendar < stamp && age > 0) age = Long.MIN_VALUE;
        return playerTicks(level) - Math.clamp(age, minimumAge, maximumAge);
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
        final boolean running = !empty || !SurvivalConfig.get().stopTimeWhenEmpty();
        final ClockInstance clock = server.clockManager().getInstance(clock(server));
        if (!managesClock(server))
        {
            // Player time still drives food and devices, but vanilla worlds keep
            // their own clock rate and never get paused by the TFC calendar.
            if (state.pausedWhenEmpty) pauseWhenEmpty(server, state, false);
            if (running && server.tickRateManager().runsNormally())
                target(server).setAttached(CALENDAR, new State(state.daysInMonth, state.offset, state.playerTicks + 1, false, -1));
            return;
        }
        if (!running && !state.pausedWhenEmpty && !clock.isPaused())
        {
            pauseWhenEmpty(server, state, true);
        }
        else if (running)
        {
            if (state.pausedWhenEmpty)
            {
                pauseWhenEmpty(server, state, false);
            }
            if (server.tickRateManager().runsNormally())
            {
                // Sleeping advances the native clock directly. Count the skipped night for timers too.
                final long delta = clock.totalTicks() - state.previousClock;
                final long elapsed = state.previousClock >= 0 && delta > Math.ceil(clock.rate()) && !clock.isPaused() && clock.rate() > 0 && Float.isFinite(clock.rate())
                    ? CalendarMath.scale(delta, clock.rate(), true) : 1;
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
        sync(server);
    }

    static void setMonthLength(MinecraftServer server, int days)
    {
        final State state = state(server);
        final CalendarDate date = now(server.overworld());
        final long offset = Math.addExact(state.offset, Math.subtractExact(date.withMonthLength(days).ticks(), date.ticks()));
        target(server).setAttached(CALENDAR, new State(days, offset, state.playerTicks, state.pausedWhenEmpty, state.previousClock));
        sync(server);
    }

    public static void skip(MinecraftServer server, long ticks)
    {
        final State state = state(server);
        final Holder<WorldClock> clock = clock(server);
        final ClockInstance instance = server.clockManager().getInstance(clock);
        final long playerTicks = instance.isPaused() && !state.pausedWhenEmpty || instance.rate() == 0
            ? state.playerTicks : CalendarMath.skip(state.playerTicks, ticks, instance.rate());
        final long targetTime = Math.addExact(instance.totalTicks(), ticks);
        Math.addExact(targetTime, state.offset);
        server.clockManager().setTotalTicks(clock, targetTime);
        target(server).setAttached(CALENDAR, new State(state.daysInMonth, state.offset, playerTicks, state.pausedWhenEmpty, targetTime));
        sync(server);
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
