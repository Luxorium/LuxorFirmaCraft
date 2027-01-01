/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugGroups;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec2;
import net.dries007.tfc.fabric.config.TFCConfig;

/** Client-side counterpart of TFC's climate and calendar F3 text. */
public final class ClimateDebug
{
    public static void display(DebugScreenDisplayer out, LevelChunk chunk)
    {
        final Minecraft mc = Minecraft.getInstance();
        if (!TFCConfig.CLIENT.enableDebug.get() || mc.level == null || mc.player == null || mc.getCameraEntity() == null || mc.level.dimension() != Level.OVERWORLD) return;
        final var model = WeatherClientClimate.model(mc.player);
        if (model == null || !model.managed()) return;
        final BlockPos pos = mc.player.blockPosition();
        if (chunk == null || chunk.getPos().x() != pos.getX() >> 4 || chunk.getPos().z() != pos.getZ() >> 4) return;
        final var calendar = CalendarSystem.snapshot(mc.player).orElse(null);
        final var date = CalendarSystem.clientDate(mc.player).orElse(null);
        final var climate = WeatherClientClimate.localClimate(chunk);
        final var local = WeatherClientClimate.local(mc.player, chunk, pos);
        final var wind = WeatherClientClimate.wind(mc.player);
        for (String line : lines(pos, calendar, date, climate, local, wind)) out.addToGroup(DebugGroups.POSITION, line);
    }

    static List<String> lines(BlockPos pos, CalendarSystem.Snapshot calendar, CalendarDate date,
        LegacyClimate climate, WeatherClientClimate.Local local, Vec2 wind)
    {
        final List<String> lines = new ArrayList<>();
        lines.add("§bTerraFirmaCraft");
        if (calendar == null || date == null) lines.add("[Waiting for calendar data]");
        else
        {
            final Component month = Component.translatable("tfc.enum.month." + date.month().name().toLowerCase(Locale.ROOT));
            final String time = Component.translatable("tfc.tooltip.calendar_hour_minute_month_day_year",
                "%d:%02d".formatted(date.hour(), date.minute()), month, date.day(), date.year()).getString();
            lines.add("Date: %s Tick: %d Calendar: %d".formatted(time, calendar.playerTicks(), date.ticks()));
        }
        if (climate == null || local == null) lines.add("[Waiting for chunk climate data]");
        else
        {
            final var values = climate.climate(pos.getX(), pos.getZ(), 0);
            final float u = (pos.getX() & 15) / 16f, v = (pos.getZ() & 15) / 16f;
            final float base = climate.baseGroundwater().getValue(u, v);
            lines.add("Temperature: Sea Level Avg: %.3f Avg: %.3f Now: %.3f".formatted(values.temperature(),
                SurvivalClimate.averageTemperature(pos.getY(), values.temperature()), local.temperature()));
            lines.add("Rain: Avg: %.3f Var: %.3f Now: %.3f".formatted(values.rainfall(), values.rainfallVariance(), local.rainfall()));
            lines.add("Water: Avg: %.3f Base: %.3f Now: %.3f".formatted(
                Math.clamp(base + values.rainfall(), 0f, 500f), base, Math.clamp(base + local.rainfall(), 0f, 1000f)));
            lines.add("F: " + climate.forestType().getSerializedName());
        }
        lines.add(Component.translatable("tfc.tooltip.wind_speed", Mth.floor(wind.length() * 115),
            "%.0f".formatted(Math.abs(wind.x * 100)), Component.translatable(wind.x > 0 ? "tfc.enum.direction.east" : "tfc.enum.direction.west"),
            "%.0f".formatted(Math.abs(wind.y * 100)), Component.translatable(wind.y > 0 ? "tfc.enum.direction.south" : "tfc.enum.direction.north")).getString());
        return lines;
    }

    private ClimateDebug() {}
}
