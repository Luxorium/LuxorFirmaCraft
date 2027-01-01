/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec2;
import net.dries007.tfc.fabric.config.TFCConfig;
import net.dries007.tfc.fabric.rotation.Rotation;

/** Mechanical and instrument entries from TFC's shared block-entity tooltips. */
final class MachineInspection
{
    static void register(InspectionTips.Blocks callbacks)
    {
        callbacks.register("axle", MachineInspection::rotating, MechanicalAxle.Shaft.class);
        callbacks.register("encased_axle", MachineInspection::rotating, MechanicalAxle.Encased.class);
        callbacks.register("clutch", MachineInspection::rotating, MechanicalAxle.Clutch.class);
        callbacks.register("gearbox", MachineInspection::rotating, MechanicalGearbox.class);
        callbacks.register("crankshaft", MachineInspection::rotating, HeatingCrankshaft.class);
        callbacks.register("quern", MachineInspection::rotating, PotteryQuern.class);
        callbacks.register("creative_motor", MachineInspection::source, MechanicalMotor.class);
        callbacks.register("water_wheel", MachineInspection::source, MechanicalWheel.class);
        callbacks.register("windmill", MachineInspection::source, MechanicalWindmill.class);
        callbacks.register("calendar_clock", MachineInspection::clock, ClimateInstruments.Clock.class);
        callbacks.register("thermometer", MachineInspection::thermometer, ClimateInstruments.Thermometer.class);
        callbacks.register("anemometer", MachineInspection::anemometer, ClimateInstruments.Wind.class);
        callbacks.register("vane", MachineInspection::vane, Vane.class);
        callbacks.register("trip_hammer", MachineInspection::tripHammer, TripHammer.class);
    }

    private static void rotating(Level level, BlockState state, BlockPos pos, BlockEntity entity, Player player, Consumer<Component> tooltip)
    {
        float speed = 0;
        if (level instanceof ServerLevel && entity instanceof MechanicalPart part)
        {
            final Rotation rotation = part.mechanicalNode().rotation();
            if (rotation != null) speed = Math.abs(rotation.positiveSpeed());
        }
        else if (entity instanceof Mechanical.Data data) speed = data.inspectionSpeed();
        else if (entity instanceof MechanicalWindmill.Data data) speed = data.inspectionSpeed();
        else if (entity instanceof HeatingCrankshaft.Data data) speed = data.inspectionSpeed();
        else if (entity instanceof PotteryQuern.QuernEntity data) speed = data.inspectionSpeed();
        Component line = rotation(speed);
        if (line != null) tooltip.accept(line);
    }

    static Component rotation(float speed)
    {
        if (!(speed > 0) || !Float.isFinite(speed)) return null;
        final var style = TFCConfig.CLIENT.rotationDisplayStyle.get();
        float radians = speed * 20f;
        String value = switch (style)
        {
            case RADIANS_PER_SECOND -> String.format(Locale.ROOT, "%.2f", radians);
            case DEGREES_PER_SECOND -> String.format(Locale.ROOT, "%.2f", radians * Mth.RAD_TO_DEG);
            case REVOLUTIONS_PER_SECOND -> String.format(Locale.ROOT, "%.4f", radians / Mth.TWO_PI);
            case REVOLUTIONS_PER_MINUTE -> String.format(Locale.ROOT, "%.1f", radians / Mth.TWO_PI * 60f);
        };
        return Component.translatable("tfc.tooltip.rotation.angular_velocity." + style.name().toLowerCase(Locale.ROOT), value);
    }

    private static void source(Level level, BlockState state, BlockPos pos, BlockEntity entity, Player player, Consumer<Component> tooltip)
    {
        rotating(level, state, pos, entity, player, tooltip);
        if (entity instanceof MechanicalWindmill.Data windmill)
        {
            if (state.getValue(MechanicalWindmill.COUNT) == 1) tooltip.accept(Component.translatable("tfc.tooltip.rotation.cannot_rotate.too_few_blades"));
            if (level instanceof ServerLevel && windmill.inspectionObstructed()) tooltip.accept(Component.translatable("tfc.tooltip.rotation.cannot_rotate.obstructed"));
        }
        else if (level instanceof ServerLevel && state.getBlock() instanceof MechanicalWheel && entity instanceof Mechanical.Data wheel && wheel.obstructed)
            tooltip.accept(Component.translatable("tfc.tooltip.rotation.cannot_rotate.obstructed"));
    }

    private static void clock(Level level, BlockState state, BlockPos pos, BlockEntity entity, Player player, Consumer<Component> tooltip)
    {
        if (!(entity instanceof ClimateInstruments.Data)) return;
        tooltip.accept(Component.translatable("tfc.tooltip.calendar_clock_" + state.getValue(ClimateInstruments.CLOCK_MODE).getSerializedName() + "_mode"));
        final CalendarDate date = level instanceof ServerLevel server ? CalendarSystem.now(server) : CalendarSystem.clientDate(player).orElse(null);
        if (date != null) tooltip.accept(Component.translatable("tfc.tooltip.calendar_hour_minute_month_day_year",
            String.format(Locale.ROOT, "%d:%02d", date.hour(), date.minute()),
            Component.translatable("tfc.enum.month." + date.month().name().toLowerCase(Locale.ROOT)), date.day(), date.year()));
    }

    private static void thermometer(Level level, BlockState state, BlockPos pos, BlockEntity entity, Player player, Consumer<Component> tooltip)
    {
        if (!(entity instanceof ClimateInstruments.Data)) return;
        final boolean attached = state.getValue(ClimateInstruments.THERMOMETER_ATTACHED);
        tooltip.accept(Component.translatable(attached ? "tfc.tooltip.thermometer_device_mode" : "tfc.tooltip.thermometer_ambient_mode"));
        if (attached)
        {
            if (!(level instanceof ServerLevel)) return;
            final var behind = pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
            final BlockEntity target = level.getBlockEntity(behind);
            final float value = target instanceof FirepitData pit ? pit.grillTemperature() : target instanceof ForgeData forge ? forge.meters.get(0)
                : target instanceof CrucibleData crucible ? crucible.temperature() : 0;
            tooltip.accept(heat(value));
        }
        else
        {
            Float temp = level instanceof ServerLevel server ? SurvivalClimate.temperature(server, player.blockPosition())
                : SurvivalClimate.snapshot(player).map(SurvivalClimate.Snapshot::temperature).orElse(null);
            if (temp != null) tooltip.accept(climate(temp));
        }
    }

    private static void anemometer(Level level, BlockState state, BlockPos pos, BlockEntity entity, Player player, Consumer<Component> tooltip)
    {
        if (!(entity instanceof ClimateInstruments.Data)) return;
        final Vec2 wind = wind(level, player);
        if (wind != null) tooltip.accept(Component.translatable("tfc.tooltip.anemometer_speed", String.format(Locale.ROOT, "%.0f", wind.length() * 115f)));
    }

    private static void vane(Level level, BlockState state, BlockPos pos, BlockEntity entity, Player player, Consumer<Component> tooltip)
    {
        if (!(entity instanceof Vane.Data)) return;
        final Vec2 wind = wind(level, player);
        if (wind != null) tooltip.accept(Component.translatable("tfc.tooltip.vane_direction", cardinal(wind)));
    }

    private static Vec2 wind(Level level, Player player)
    {
        if (level instanceof ServerLevel server)
        {
            final CalendarDate date = CalendarSystem.now(server);
            return SurvivalWeather.wind(server, player.blockPosition(), date.ticks(), date.daysInMonth());
        }
        return CalendarSystem.snapshot(player).isPresent() ? WeatherClientClimate.wind(player) : null;
    }

    static Component cardinal(Vec2 wind)
    {
        float angle = (float) Mth.atan2(wind.y, wind.x);
        if (angle < 0) angle += Mth.TWO_PI;
        angle += Mth.HALF_PI;
        if (angle > Mth.TWO_PI) angle -= Mth.TWO_PI;
        final float degrees = angle * Mth.RAD_TO_DEG;
        int index = 0;
        for (int i = 1; i <= 15; i++)
            if (degrees <= i * 22.5f + 11.25f && degrees >= i * 22.5f - 11.25f) { index = i; break; }
        final String[] principal = {"north", "east", "south", "west"};
        final String[] diagonal = {"northeast", "southeast", "southwest", "northwest"};
        if ((index & 3) == 0) return Component.translatable("tfc.enum.direction." + principal[index / 4]);
        if ((index & 3) == 2) return Component.translatable("tfc.direction.cardinal_" + diagonal[index / 4]);
        final int first = index % 4 == 1 ? index / 4 : (index / 4 + 1) % 4;
        return Component.translatable("tfc.direction.cardinal_granular", Component.translatable("tfc.enum.direction." + principal[first]),
            Component.translatable("tfc.direction.cardinal_" + diagonal[index / 4]));
    }

    private static void tripHammer(Level level, BlockState state, BlockPos pos, BlockEntity entity, Player player, Consumer<Component> tooltip)
    {
        if (entity instanceof TripHammer.Data hammer)
        {
            final var stack = hammer.hammer();
            if (stack.is(TripHammer.HAMMERS))
            {
                tooltip.accept(stack.getHoverName());
                if (stack.isDamageableItem()) tooltip.accept(Component.translatable("item.durability", stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()));
            }
        }
    }

    private static Component climate(float value)
    {
        final var style = SurvivalHudConfig.climate;
        final float converted = switch (style) {
            case CELSIUS -> value; case FAHRENHEIT -> value * 1.8f + 32f;
            case KELVIN -> value + 273.15f; case RANKINE -> value * 1.8f + 491.67f;
        };
        return Component.translatable("tfc.tooltip.temperature_" + style.name().toLowerCase(Locale.ROOT), String.format(Locale.ROOT, "%.1f", converted));
    }

    private static Component heat(float value)
    {
        final var style = SurvivalHudConfig.heat;
        if (style == SurvivalHudConfig.HeatStyle.COLOR && value > 0)
        {
            final float[] limits = {0, 80, 210, 480, 580, 730, 930, 1100, 1300, 1400, 1500, 1600};
            final String[] names = {"warming", "hot", "very_hot", "faint_red", "dark_red", "bright_red", "orange", "yellow", "yellow_white", "white", "brilliant_white"};
            int i = 0;
            while (i < names.length - 1 && value >= limits[i + 1]) i++;
            final net.minecraft.ChatFormatting[] colors = {net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.GRAY,
                net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.DARK_RED, net.minecraft.ChatFormatting.DARK_RED,
                net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.GOLD, net.minecraft.ChatFormatting.YELLOW,
                net.minecraft.ChatFormatting.YELLOW, net.minecraft.ChatFormatting.WHITE, net.minecraft.ChatFormatting.WHITE};
            var line = Component.translatable("tfc.enum.heat." + names[i]).withStyle(colors[i]);
            if (i < names.length - 1) for (int j = 1; j <= 4; j++) if (value > limits[i] + j * .2f * (limits[i + 1] - limits[i])) line.append("\u066d");
            return line;
        }
        final float converted = switch (style) {
            case COLOR, CELSIUS -> value; case FAHRENHEIT -> value * 1.8f + 32f;
            case KELVIN -> value + 273.15f; case RANKINE -> value * 1.8f + 491.67f;
        };
        final String unit = style == SurvivalHudConfig.HeatStyle.COLOR ? "celsius" : style.name().toLowerCase(Locale.ROOT);
        return Component.translatable("tfc.tooltip.temperature_" + unit, String.format(Locale.ROOT, "%.0f", converted));
    }

    private MachineInspection() {}
}
