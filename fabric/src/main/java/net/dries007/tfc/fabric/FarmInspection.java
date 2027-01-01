/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.block.Block;
import net.dries007.tfc.fabric.config.TFCConfig;

/** Agricultural inspection data, shared by information-mod integrations. */
final class FarmInspection
{
    static void register(InspectionTips.Blocks callback)
    {
        callback.register("sapling", (level, state, pos, entity, player, out) -> {
            if (level instanceof ServerLevel server && state.getBlock() instanceof Sapling sapling && entity instanceof Sapling.Data data)
                time(server, out, sapling.growthTicks() - data.elapsed(server), true, Component.translatable("tfc.jade.ready_to_grow"));
        }, Sapling.class);
        callback.register("fruit_tree_sapling", (level, state, pos, entity, player, out) -> {
            if (!(level instanceof ServerLevel server) || !(entity instanceof BerryData data)) return;
            long duration;
            if (state.getBlock() instanceof BerryBranch.Sapling sapling) duration = BerryBranch.saplingTicks(sapling.name);
            else if (state.getBlock() instanceof BananaPlants.Sapling) duration = BananaPlants.saplingTicks();
            else return;
            time(server, out, duration - (CalendarSystem.playerTicks(server) - data.tick), true, Component.translatable("tfc.jade.ready_to_grow"));
        }, Block.class);
        callback.register("crop", (level, state, pos, entity, player, out) -> {
            if (!(state.getBlock() instanceof CropPlant)) return;
            if (state.hasProperty(CropState.PART) && state.getValue(CropState.PART) == WildCropSeason.Part.TOP) entity = level.getBlockEntity(pos.below());
            if (entity instanceof CropData crop) out.accept(Component.translatable("tfc.jade.yield", String.format(Locale.ROOT, "%.0f", crop.yield() * 100)));
        }, CropPlant.class);
        callback.register("hoe_overlay", (level, state, pos, entity, player, out) -> {
            if (level instanceof ServerLevel server && entity != null) {
                var lines = new ArrayList<Component>();
                FarmInspectionHoe.add(server, player, entity.getBlockPos(), lines);
                lines.forEach(out);
            }
        }, Block.class);
        callback.register("composter", (level, state, pos, entity, player, out) -> {
            if (!(state.getBlock() instanceof Composter) || !(entity instanceof Composter.Data data)) return;
            if (state.getValue(Composter.TYPE) == Composter.CompostType.ROTTEN) out.accept(Component.translatable("tfc.composter.rotten"));
            else if (level instanceof ServerLevel server && state.getValue(Composter.TYPE) == Composter.CompostType.NORMAL && state.getValue(Composter.STAGE) == 8)
                time(server, out, data.readyTicks(server) - (CalendarSystem.now(server).ticks() - data.lastUpdateTick()), false, null);
        }, Composter.class);
        callback.register("nest_box", (level, state, pos, entity, player, out) -> {
            if (!(level instanceof ServerLevel server) || !(entity instanceof NestBox.Data nest)) return;
            for (int i = 0; i < nest.inventory.getContainerSize(); i++) {
                var stack = nest.inventory.getItem(i); var egg = stack.get(NestEgg.TYPE);
                if (egg != null) {
                    out.accept(stack.getHoverName());
                    if (egg.fertilized()) {
                        out.accept(Component.translatable("tfc.tooltip.fertilized"));
                        long days = egg.hatchDay() - CalendarSystem.now(server).totalDays();
                        out.accept(days > 0 ? Component.translatable("tfc.tooltip.egg_hatch", days) : Component.translatable("tfc.tooltip.egg_hatch_today"));
                    }
                }
            }
        }, NestBox.class);
        callback.register("lamp", (level, state, pos, entity, player, out) -> {
            if (!(level instanceof ServerLevel server) || !(entity instanceof MetalLampData lamp) || !(state.getBlock() instanceof MetalLamp)) return;
            var fuel = lamp.fuel(); if (fuel == null) return;
            if (fuel.burnRate() == -1) { if (state.getValue(MetalLamp.LIT)) out.accept(Component.translatable("tfc.jade.burn_forever")); }
            else {
                out.accept(Component.translatable("tfc.jade.burn_rate", fuel.burnRate()));
                long amount = lamp.amount() / MetalLampData.PER_MB;
                if (amount > 0) time(server, out, amount * fuel.burnRate(), false, null);
            }
        }, MetalLamp.class);
        callback.register("torch", timer(Torches::burnTicks), Torches.Standing.class);
        callback.register("wall_torch", timer(Torches::burnTicks), Torches.Wall.class);
        callback.register("candle", timer(Candles::burnTicks), Candles.Candle.class);
        callback.register("candle_cake", timer(Candles::burnTicks), Candles.CandleCake.class);
        callback.register("jack_o_lantern", (level, state, pos, entity, player, out) -> {
            if (level instanceof ServerLevel server && entity instanceof BerryTickCounter counter && FiremakingConfig.jackOLanternTicks() > 0)
                time(server, out, FiremakingConfig.jackOLanternTicks() - (CalendarSystem.playerTicks(server) - counter.lastTick()), true, null);
        }, FireJackLantern.class);
        callback.register("mud_bricks", (level, state, pos, entity, player, out) -> {
            if (!(state.getBlock() instanceof ChiselDryingBrick) || !(entity instanceof BerryTickCounter counter)) return;
            if (state.getValue(ChiselDryingBrick.DRIED)) out.accept(Component.translatable("tfc.jade.dried_mud_bricks"));
            else if (level.isRainingAt(pos.above())) out.accept(Component.translatable("tfc.jade.raining_mud_bricks").withStyle(ChatFormatting.BLUE));
            else if (level instanceof ServerLevel server && TFCConfig.SERVER.mudBricksTicks.get() >= 0)
                time(server, out, TFCConfig.SERVER.mudBricksTicks.get() - (CalendarSystem.playerTicks(server) - counter.lastTick()), true, Component.translatable("tfc.jade.mud_bricks_nearly_done"));
        }, ChiselDryingBrick.class);
        callback.register("decaying", (level, state, pos, entity, player, out) -> {
            if (!(level instanceof ServerLevel server) || !(entity instanceof GroundFruit.Data data)) return;
            var stack = data.inspectionStack(); if (stack.isEmpty()) return;
            out.accept(stack.getHoverName());
            var profile = SurvivalFood.profile(stack); if (profile == null) return;
            var food = stack.get(SurvivalFood.TYPE); if (food == null) return;
            long left = food.remaining(profile, CalendarSystem.playerTicks(server));
            if (left <= 0) out.accept(Component.translatable("tfc.tooltip.food_rotten").withStyle(ChatFormatting.RED));
            else if (food.creationDate() == -3) out.accept(Component.translatable("tfc.tooltip.food_infinite_expiry").withStyle(ChatFormatting.GOLD));
            else if (left != Long.MAX_VALUE) out.accept(Component.translatable("tfc.tooltip.food_expiry_left", delta(server, left, true)).withStyle(ChatFormatting.DARK_GREEN));
            if (left > 0) {
                var nutrition = new ArrayList<Component>();
                if (profile.saturation() > 0) nutrition.add(Component.translatable("tfc.tooltip.nutrition_saturation", (int) (profile.saturation() * 5)).withStyle(ChatFormatting.GRAY));
                if (profile.water() > 0) nutrition.add(Component.translatable("tfc.tooltip.nutrition_water", (int) profile.water()).withStyle(ChatFormatting.GRAY));
                ChatFormatting[] colors = {ChatFormatting.GOLD, ChatFormatting.GREEN, ChatFormatting.DARK_GREEN, ChatFormatting.RED, ChatFormatting.DARK_PURPLE};
                for (int i = 0; i < profile.nutrients().length && i < colors.length; i++) if (profile.nutrients()[i] > 0)
                    nutrition.add(Component.literal(" - ").append(Component.translatable("tfc.enum.nutrient." + SurvivalNutrition.NAMES[i]))
                        .append(": " + String.format(Locale.ROOT, "%.1f", profile.nutrients()[i])).withStyle(colors[i]));
                if (!nutrition.isEmpty()) {
                    if (player.isShiftKeyDown()) { out.accept(Component.translatable("tfc.tooltip.nutrition").withStyle(ChatFormatting.GRAY)); nutrition.forEach(out); }
                    else out.accept(Component.translatable("tfc.tooltip.hold_shift_for_nutrition_info").withStyle(ChatFormatting.ITALIC, ChatFormatting.GRAY));
                }
            }
            for (var trait : food.traits()) {
                final float modifier = FoodDecayConfig.trait(trait, FoodDecayConfig.forPlayer(player));
                final var definition = FoodTraits.REGISTRY.getValue(trait);
                if (definition == null || definition.translationKey() == null || Float.isNaN(modifier)) continue;
                final var line = Component.translatable(definition.translationKey());
                out.accept(modifier > 1 ? line.withStyle(ChatFormatting.RED) : line);
            }
        }, GroundFruit.class);
        callback.register("buoy", (level, state, pos, entity, player, out) -> {
            if (entity instanceof BuoyData buoy) {
                if (!buoy.hasTrap) out.accept(Component.translatable("tfc.jade.buoy.no_trap"));
                else out.accept(Component.translatable(buoy.disconnected() ? "tfc.jade.buoy.line_broken" : "tfc.jade.buoy.trap", buoy.ropes));
            }
        }, Buoy.class);
        callback.register("lobster_trap", (level, state, pos, entity, player, out) -> {
            if (entity instanceof LobsterTrapData trap) out.accept(Component.translatable("tfc.jade.lobster_trap.bait", trap.bait, 3));
        }, LobsterTrap.class);
    }

    private static InspectionTips.BlockTip timer(java.util.function.IntSupplier ticks)
    {
        return (level, state, pos, entity, player, out) -> {
            final int duration = ticks.getAsInt();
            if (level instanceof ServerLevel server && entity instanceof BerryTickCounter counter && duration > 0)
                time(server, out, duration - (CalendarSystem.playerTicks(server) - counter.lastTick()), true, null);
        };
    }
    private static void time(ServerLevel level, Consumer<Component> out, long ticks, boolean playerTicks, Component ready)
    {
        if (ticks > 0) out.accept(Component.translatable("tfc.jade.time_left", delta(level, ticks, playerTicks)));
        else if (ready != null) out.accept(ready);
    }
    private static Component delta(ServerLevel level, long ticks, boolean playerTicks)
    {
        var clock = level.getServer().clockManager().getInstance(level.registryAccess().getOrThrow(WorldClocks.OVERWORLD));
        if (playerTicks && Float.isFinite(clock.rate()) && clock.rate() > 0) ticks = Math.round(ticks * (double) clock.rate());
        long hours = ticks / CalendarDate.HOUR;
        if (hours < 24) return Component.translatable("tfc.tooltip.time_delta_hours_minutes", hours, String.format(Locale.ROOT, "%02d", (ticks % CalendarDate.HOUR) * 60 / CalendarDate.HOUR));
        long days = ticks / CalendarDate.DAY, months = days / CalendarSystem.now(level).daysInMonth(), years = months / 12;
        if (months < 1) return Component.translatable("tfc.tooltip.time_delta_days", days);
        if (years < 1) return Component.translatable("tfc.tooltip.time_delta_months_days", months, days % CalendarSystem.now(level).daysInMonth());
        return Component.translatable("tfc.tooltip.time_delta_years_months_days", years, months % 12, days % CalendarSystem.now(level).daysInMonth());
    }
    private FarmInspection() {}
}
