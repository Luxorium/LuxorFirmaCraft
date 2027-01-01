/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import java.util.Locale;
import java.util.ArrayList;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class SurvivalClient
{
    private static int cooldown;
    private static KeyMapping chiselMode;
    private static KeyMapping placeBlock;

    public static void register()
    {
        SurvivalHud.register();
        SurvivalActionOverlays.register();
        SurvivalInfoClient.register();
        SurvivalInventoryTabs.register();
        SurvivalCreativeTabs.register();
        SurvivalGuideLookup.register();
        chiselMode = KeyMappingHelper.registerKeyMapping(new KeyMapping("tfc.key.cycle_chisel_mode",
            com.mojang.blaze3d.platform.InputConstants.KEY_M, KeyMapping.Category.GAMEPLAY), KeyMappingContext.IN_GAME);
        placeBlock = KeyMappingHelper.registerKeyMapping(new KeyMapping("tfc.key.place_block",
            com.mojang.blaze3d.platform.InputConstants.KEY_V, KeyMapping.Category.GAMEPLAY), KeyMappingContext.IN_GAME);
        ItemTooltipCallback.EVENT.register((stack, context, flag, tooltip) -> describe(stack, tooltip));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (cooldown > 0) cooldown--;
            while (placeBlock.consumeClick())
            {
                if (client.player != null && client.gui.screen() == null && !client.isPaused()
                    && ClientPlayNetworking.canSend(PotteryPlacedItem.Place.TYPE))
                    ClientPlayNetworking.send(new PotteryPlacedItem.Place());
            }
            while (chiselMode.consumeClick())
            {
                if (client.player != null && client.gui.screen() == null && !client.isPaused()
                    && ClientPlayNetworking.canSend(OreChisel.Cycle.TYPE))
                    ClientPlayNetworking.send(new OreChisel.Cycle());
            }
            if (client.player != null && client.gui.screen() == null && !client.isPaused() && client.options.keyUse.isDown()
                && cooldown == 0 && Survival.facingWater(client.player)
                && ClientPlayNetworking.canSend(Survival.Drink.TYPE))
            {
                ClientPlayNetworking.send(new Survival.Drink());
                cooldown = 11;
            }
        });
    }

    private static void describe(ItemStack stack, List<Component> tooltip)
    {
        final var crucible = stack.get(CrucibleData.CONTENTS);
        final MetalAlloy molten = crucible == null ? null : CrucibleData.decodeAlloy(crucible.getCompoundOrEmpty("fluid"));
        if (molten != null && molten.amount() > 0 && Minecraft.getInstance().level != null)
            tooltip.add(Component.translatable("tfc.tooltip.fluid_units_of", molten.amount(), Component.translatable("fluid.tfc.metal." + molten.result(Minecraft.getInstance().level))));
        final GlassOperation tool = GlassOperation.forItem(stack, GlassOperation.Kind.TOOL);
        if (tool != null) tooltip.add(Component.translatable("tfc.tooltip.glass.tool_description", Component.translatable("glass_operation." + tool.id().toLanguageKey())));
        final GlassOperations glass = stack.getOrDefault(GlassOperations.TYPE, GlassOperations.EMPTY);
        if (!glass.batch().isEmpty())
        {
            tooltip.add(glass.batch().getHoverName());
            if (!glass.steps().isEmpty())
            {
                tooltip.add(Component.translatable("tfc.tooltip.glass.title").withStyle(ChatFormatting.AQUA));
                for (var operation : glass.steps())
                    tooltip.add(Component.literal("- ").append(Component.translatable("glass_operation." + operation.getNamespace() + "." + operation.getPath().replace('/', '.'))));
            }
        }
        describeFood(stack, tooltip);
        for (ItemStack ingredient : RecipeMeal.ingredients(stack))
            if (!ingredient.isEmpty())
                tooltip.add(Component.literal(ingredient.getCount() + " x ").append(ingredient.getHoverName()).withStyle(ChatFormatting.GRAY));
        final var fuel = net.dries007.tfc.fabric.util.data.Fuel.get(stack);
        if (fuel != null)
        {
            final Player player = Minecraft.getInstance().player;
            final int month = player == null ? CalendarDate.DEFAULT_MONTH_LENGTH : CalendarSystem.clientDate(player)
                .map(CalendarDate::daysInMonth).orElse(CalendarDate.DEFAULT_MONTH_LENGTH);
            final Component heat = FieldGuideBook.heatTemperature(fuel.temperature(), false).copy()
                .withStyle(FieldGuideBook.heat(fuel.temperature()).getStyle());
            tooltip.add(Component.translatable("tfc.tooltip.fuel_burns_at", heat, timeDelta(fuel.duration(), month)));
        }
        final var fertilizer = net.dries007.tfc.fabric.util.data.Fertilizer.get(stack);
        if (fertilizer != null)
        {
            if (fertilizer.nitrogen() != 0) tooltip.add(Component.translatable("tfc.tooltip.fertilizer.nitrogen", String.format(Locale.ROOT, "%.1f", fertilizer.nitrogen() * 100)));
            if (fertilizer.phosphorus() != 0) tooltip.add(Component.translatable("tfc.tooltip.fertilizer.phosphorus", String.format(Locale.ROOT, "%.1f", fertilizer.phosphorus() * 100)));
            if (fertilizer.potassium() != 0) tooltip.add(Component.translatable("tfc.tooltip.fertilizer.potassium", String.format(Locale.ROOT, "%.1f", fertilizer.potassium() * 100)));
        }
        final Player reader = Minecraft.getInstance().player;
        ItemNotesClient.add(stack, tooltip, ItemNotesClient.shift(), reader == null ? CalendarDate.DEFAULT_MONTH_LENGTH
            : CalendarSystem.clientDate(reader).map(CalendarDate::daysInMonth).orElse(CalendarDate.DEFAULT_MONTH_LENGTH));
        if (net.dries007.tfc.fabric.util.data.Deposit.get(stack) != null)
            tooltip.add(Component.translatable("tfc.tooltip.usable_in_sluice_and_pan").withStyle(ChatFormatting.GRAY));
    }

    public static boolean rotten(ItemStack stack)
    {
        final SurvivalFood component = stack.get(SurvivalFood.TYPE);
        if (component == null || component.creationDate() == -1) return false;
        final Player player = Minecraft.getInstance().player;
        if (player == null) return false;
        final var profile = SurvivalFood.profile(stack);
        return profile != null && component.remaining(profile,
            ((AttachmentTarget) player).getAttachedOrElse(Survival.FOOD_CLOCK, 0L), FoodDecayConfig.forPlayer(player)) <= 0;
    }

    private static void describeFood(ItemStack stack, List<Component> tooltip)
    {
        final Player player = Minecraft.getInstance().player;
        final SurvivalFood.Profile food = SurvivalFood.profile(stack);
        if (player == null || food == null) return;
        final SurvivalFood component = stack.getOrDefault(SurvivalFood.TYPE, SurvivalFood.UNDATED);
        final long now = ((AttachmentTarget) player).getAttachedOrElse(Survival.FOOD_CLOCK, 0L);
        final long left = component.remaining(food, now, FoodDecayConfig.forPlayer(player));
        if (left <= 0)
        {
            tooltip.add(Component.translatable("tfc.tooltip.food_rotten").withStyle(ChatFormatting.RED));
            if (((stack.hashCode() * 1928634918231L) & 0xFF) == 0) tooltip.add(Component.translatable("tfc.tooltip.food_rotten_special").withStyle(ChatFormatting.RED));
        }
        else
        {
            if (component.creationDate() == -3)
                tooltip.add(Component.translatable("tfc.tooltip.food_infinite_expiry").withStyle(ChatFormatting.GOLD));
            else if (left != Long.MAX_VALUE && SurvivalHudConfig.foodExpiry != SurvivalHudConfig.FoodExpiryStyle.NONE)
            {
                final var clock = player.level().clockManager().getInstance(player.level().registryAccess().getOrThrow(net.minecraft.world.clock.WorldClocks.OVERWORLD));
                final float rate = clock.rate();
                final long calendarTicks = Math.round(left * (double) (Float.isFinite(rate) && rate > 0 ? rate : 1));
                final Component duration = timeDelta(calendarTicks, CalendarSystem.clientDate(player).map(CalendarDate::daysInMonth).orElse(CalendarDate.DEFAULT_MONTH_LENGTH));
                final Component date = CalendarSystem.clientDate(player).map(current -> exactDate(current, calendarTicks)).orElse(null);
                final Component expiry = switch (SurvivalHudConfig.foodExpiry)
                {
                    case EXPIRY -> date == null ? Component.translatable("tfc.tooltip.food_expiry_left", duration)
                        : Component.translatable("tfc.tooltip.food_expiry_date", date);
                    case BOTH -> date == null ? Component.translatable("tfc.tooltip.food_expiry_left", duration)
                        : Component.translatable("tfc.tooltip.food_expiry_date_and_left", date, duration);
                    case TIME_LEFT -> Component.translatable("tfc.tooltip.food_expiry_left", duration);
                    case NONE -> Component.empty();
                };
                tooltip.add(expiry.copy().withStyle(ChatFormatting.DARK_GREEN));
            }

            final List<Component> nutrition = new ArrayList<>();
            if (food.saturation() > 0)
                nutrition.add(Component.translatable("tfc.tooltip.nutrition_saturation", (int) (food.saturation() * 5)).withStyle(ChatFormatting.GRAY));
            if (food.water() > 0)
                nutrition.add(Component.translatable("tfc.tooltip.nutrition_water", (int) food.water()).withStyle(ChatFormatting.GRAY));
            final ChatFormatting[] colors = {ChatFormatting.GOLD, ChatFormatting.GREEN, ChatFormatting.DARK_GREEN, ChatFormatting.RED, ChatFormatting.DARK_PURPLE};
            for (int i = 0; i < food.nutrients().length && i < colors.length; i++)
                if (food.nutrients()[i] > 0)
                    nutrition.add(Component.literal(" - ").append(Component.translatable("tfc.enum.nutrient." + SurvivalNutrition.NAMES[i]))
                        .append(": " + String.format(Locale.ROOT, "%.1f", food.nutrients()[i])).withStyle(colors[i]));
            if (!nutrition.isEmpty())
            {
                if (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT))
                {
                    tooltip.add(Component.translatable("tfc.tooltip.nutrition").withStyle(ChatFormatting.GRAY));
                    tooltip.addAll(nutrition);
                }
                else tooltip.add(Component.translatable("tfc.tooltip.hold_shift_for_nutrition_info").withStyle(ChatFormatting.ITALIC, ChatFormatting.GRAY));
            }
        }
        for (var trait : component.traits())
        {
            final float modifier = FoodDecayConfig.trait(trait, FoodDecayConfig.forPlayer(player));
            final var definition = FoodTraits.REGISTRY.getValue(trait);
            if (definition == null || definition.translationKey() == null || Float.isNaN(modifier)) continue;
            final var line = Component.translatable(definition.translationKey());
            tooltip.add(modifier > 1 ? line.withStyle(ChatFormatting.RED) : line);
        }
    }

    private static Component exactDate(CalendarDate current, long offset)
    {
        final long ticks;
        try { ticks = Math.addExact(current.ticks(), offset); }
        catch (ArithmeticException ignored) { return Component.translatable("tfc.field_guide.indefinitely"); }
        final CalendarDate date = new CalendarDate(ticks, current.daysInMonth());
        return Component.translatable("tfc.tooltip.calendar_hour_minute_month_day_year",
            String.format(Locale.ROOT, "%d:%02d", date.hour(), date.minute()),
            Component.translatable("tfc.enum.month." + date.month().name().toLowerCase(Locale.ROOT)), date.day(), date.year());
    }

    static Component timeDelta(long ticks, int daysInMonth)
    {
        final long hours = ticks / CalendarDate.HOUR;
        if (hours < 24) return Component.translatable("tfc.tooltip.time_delta_hours_minutes", hours,
            String.format(Locale.ROOT, "%02d", (ticks % CalendarDate.HOUR) * 60 / CalendarDate.HOUR));
        final long days = ticks / CalendarDate.DAY, months = days / daysInMonth, years = months / 12;
        if (months < 1 || SurvivalHudConfig.timeDelta == SurvivalHudConfig.TimeDeltaStyle.DAYS)
            return Component.translatable("tfc.tooltip.time_delta_days", days);
        if (years < 1 || SurvivalHudConfig.timeDelta == SurvivalHudConfig.TimeDeltaStyle.DAYS_MONTHS)
            return Component.translatable("tfc.tooltip.time_delta_months_days", months, days % daysInMonth);
        return Component.translatable("tfc.tooltip.time_delta_years_months_days", years, months % 12, days % daysInMonth);
    }
}
