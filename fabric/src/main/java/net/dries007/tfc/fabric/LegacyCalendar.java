/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.clock.ClockState;

/** The on-disk fields of TFC's 1.21.x CalendarWorldData. */
record LegacyCalendar(int days, long playerTicks, long calendarTicks, float rate, float partial)
{
    static Optional<LegacyCalendar> read(Path world)
    {
        // The vanilla upgrade can move old SavedData into the minecraft namespace.
        for (String name : new String[]{"data/tfc_calendar.dat", "data/minecraft/tfc_calendar.dat",
            "dimensions/minecraft/overworld/data/tfc_calendar.dat", "dimensions/minecraft/overworld/data/minecraft/tfc_calendar.dat"})
        {
            Path path = world.resolve(name);
            if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) continue;
            try
            {
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || !path.toRealPath().startsWith(world.toRealPath()))
                    throw new IOException("Invalid TFC calendar file");
                CompoundTag root = NbtIo.readCompressed(path, NbtAccounter.create(1 << 20));
                CompoundTag data = root.getCompound("data").orElseThrow().getCompound("calendar").orElseThrow();
                return Optional.of(new LegacyCalendar(data.getInt("daysInMonth").orElseThrow(),
                    data.getLong("playerTime").orElseThrow(), data.getLong("calendarTime").orElseThrow(),
                    data.getFloat("calendarTickRate").orElseThrow(), data.getFloat("calendarPartialTick").orElseThrow()));
            }
            catch (IOException | RuntimeException e)
            {
                throw new IllegalStateException("Unable to import the saved TFC calendar from " + name, e);
            }
        }
        return Optional.empty();
    }

    static boolean hasLegacyWorldTracker(Path world)
    {
        // NeoForge's level attachment survives vanilla's level.dat conversion.
        for (String name : new String[]{"data/neoforge_data_attachments.dat", "data/minecraft/neoforge_data_attachments.dat",
            "dimensions/minecraft/overworld/data/neoforge_data_attachments.dat",
            "dimensions/minecraft/overworld/data/minecraft/neoforge_data_attachments.dat"})
        {
            final Path path = world.resolve(name);
            if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) continue;
            try
            {
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || !path.toRealPath().startsWith(world.toRealPath())) return false;
                final CompoundTag root = NbtIo.readCompressed(path, NbtAccounter.create(16 << 20));
                if (root.getIntOr("DataVersion", -1) != 3955) return false;
                final var tracker = root.getCompoundOrEmpty("data").getCompound("tfc:world");
                if (tracker.isEmpty()) return false;
                final CompoundTag data = tracker.get();
                return data.getList("landslideTicks").isPresent() && data.getLongArray("isolatedPositions").isPresent()
                    && data.getList("collapsesInProgress").isPresent() && data.getBoolean("weatherEnabled").isPresent();
            }
            catch (IOException | RuntimeException e)
            {
                LFC.LOGGER.warn("Could not identify the legacy TFC world tracker", e);
                return false;
            }
        }
        return false;
    }

    /** Read only the original weather setting; other tracker work remains untouched. */
    static Optional<Boolean> readLegacyWeather(Path world)
    {
        for (String name : new String[]{"data/neoforge_data_attachments.dat", "data/minecraft/neoforge_data_attachments.dat",
            "dimensions/minecraft/overworld/data/neoforge_data_attachments.dat",
            "dimensions/minecraft/overworld/data/minecraft/neoforge_data_attachments.dat"})
        {
            final Path path = world.resolve(name);
            if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) continue;
            try
            {
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || !path.toRealPath().startsWith(world.toRealPath())) return Optional.empty();
                final CompoundTag root = NbtIo.readCompressed(path, NbtAccounter.create(16 << 20));
                if (root.getIntOr("DataVersion", -1) != 3955) return Optional.empty();
                final var tracker = root.getCompoundOrEmpty("data").getCompound("tfc:world");
                if (tracker.isEmpty()) return Optional.empty();
                final CompoundTag data = tracker.get();
                if (data.getList("landslideTicks").isEmpty() || data.getLongArray("isolatedPositions").isEmpty()
                    || data.getList("collapsesInProgress").isEmpty()) return Optional.empty();
                return data.getBoolean("weatherEnabled");
            }
            catch (IOException | RuntimeException e) { return Optional.empty(); }
        }
        return Optional.empty();
    }

    LegacyCalendar
    {
        if (days < 1 || days > 1000 || playerTicks < 0 || playerTicks == Long.MAX_VALUE ||
            !Float.isFinite(rate) || rate < 0 || !Float.isFinite(partial) || partial < 0 || partial >= 1)
            throw new IllegalArgumentException("Invalid calendar values");
    }

    ClockState clock(long nativeTicks)
    {
        return new ClockState(nativeTicks, partial, rate == 0 ? 1 : rate, rate == 0);
    }
}
