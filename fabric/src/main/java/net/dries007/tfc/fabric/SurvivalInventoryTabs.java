/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

import net.dries007.tfc.fabric.mixin.SurvivalRecipeBookAccessor;

public final class SurvivalInventoryTabs
{
    enum Tab
    {
        INVENTORY("container.inventory"), CALENDAR("tfc.screen.calendar"), NUTRITION("tfc.screen.nutrition"),
        CLIMATE("tfc.screen.climate"), BOOK("tfc.tab.field_guide");
        final String title;
        Tab(String title) { this.title = title; }
    }

    private record Visibility(boolean visible, boolean active) {}
    private static final class State
    {
        Tab current = Tab.INVENTORY;
        final Map<AbstractWidget, Visibility> hidden = new IdentityHashMap<>();
        int left, top;
    }

    private static final Map<InventoryScreen, State> STATES = new WeakHashMap<>();
    private static final Identifier ICONS = LFC.id("textures/gui/icons.png");
    private static final Identifier CALENDAR = LFC.id("textures/gui/player_calendar.png");
    private static final Identifier NUTRITION = LFC.id("textures/gui/player_nutrition.png");
    private static final Identifier CLIMATE = LFC.id("textures/gui/player_climate.png");

    private static KeyMapping stackFood;

    static boolean matchesStackFood(net.minecraft.client.input.KeyEvent event)
    { return stackFood != null && stackFood.matches(event); }

    static void register()
    {
        stackFood = KeyMappingHelper.registerKeyMapping(new KeyMapping("tfc.key.stack_food",
            com.mojang.blaze3d.platform.InputConstants.KEY_I, KeyMapping.Category.INVENTORY), KeyMappingContext.forScreen(InventoryScreen.class));
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof InventoryScreen inventory) || client.player == null
                || (client.player.isCreative() && !(screen instanceof SurvivalCreativeInventory))) return;
            ScreenKeyboardEvents.allowKeyPress(inventory).register((ignored, event) -> {
                if (KeyMappingHelper.isActiveAndMatches(stackFood, event) && ClientPlayNetworking.canSend(Survival.StackFood.TYPE))
                {
                    final double x = client.mouseHandler.getScaledXPos(client.getWindow());
                    final double y = client.mouseHandler.getScaledYPos(client.getWindow());
                    for (var child : inventory.children())
                        if (child instanceof SlotGroup group)
                            for (SlotWidget slot : group.children())
                                if (slot.isVisible() && slot.isActive() && x >= slot.getX() && x < slot.getX() + slot.getWidth()
                                    && y >= slot.getY() && y < slot.getY() + slot.getHeight())
                                {
                                    ClientPlayNetworking.send(new Survival.StackFood(slot.slot().index));
                                    return true;
                                }
                }
                return true;
            });
            final State state = STATES.computeIfAbsent(inventory, ignored -> {
                final State created = new State();
                if (inventory instanceof SurvivalCreativeInventory creative) created.current = creative.initialTab();
                return created;
            });
            ScreenEvents.remove(inventory).register(removed -> STATES.remove(inventory));
            for (Tab tab : Tab.values())
            {
                if (tab == Tab.BOOK && !SurvivalHudConfig.guideTab) continue;
                Screens.getWidgets(screen).add(new TabButton(inventory, state, tab));
            }
            if (inventory instanceof SurvivalCreativeInventory && state.current != Tab.INVENTORY)
                select(inventory, state, state.current);
        });
    }

    public static boolean isCustom(InventoryScreen screen)
    {
        final State state = STATES.get(screen);
        return state != null && state.current != Tab.INVENTORY;
    }

    public static void background(InventoryScreen screen, GuiGraphicsExtractor gui, int left, int top)
    {
        final State state = STATES.get(screen);
        if (state == null) return;
        state.left = left;
        state.top = top;
        updateVisibility(screen, state);
        drawBackground(state.current, gui, left, top);
    }

    static void drawBackground(Tab current, GuiGraphicsExtractor gui, int left, int top)
    {
        if (current == Tab.INVENTORY) return;
        final Identifier texture = switch (current)
        {
            case CALENDAR -> CALENDAR;
            case NUTRITION -> NUTRITION;
            case CLIMATE -> CLIMATE;
            default -> null;
        };
        if (texture == null) return;
        gui.nextStratum();
        gui.blit(GuiPipeline.TEXTURED, texture, left, top, 0, 0, 176, 166, 256, 256);
        final Player player = Minecraft.getInstance().player;
        if (player != null && current == Tab.NUTRITION)
        {
            final float[] scores = SurvivalNutrition.scores(player);
            for (int i = 0; i < scores.length && i < 5; i++)
            {
                final int width = (int) (Math.clamp(scores[i], 0f, 1f) * 93);
                if (width > 0) gui.blit(GuiPipeline.TEXTURED, NUTRITION, left + 76, top + 18 + 11 * i, 0, 166, width, 5, 256, 256);
            }
        }
        if (player != null && current == Tab.CALENDAR)
            CalendarSystem.clientDate(player).ifPresent(date -> {
                if (date.hour() >= 20 || date.hour() < 5)
                    gui.blit(GuiPipeline.TEXTURED, CALENDAR, left + 154, top + 3, 176, 0, 16, 16, 256, 256);
            });
    }

    public static boolean labels(InventoryScreen screen, GuiGraphicsExtractor gui)
    {
        final State state = STATES.get(screen);
        return state != null && drawLabels(state.current, gui);
    }

    static boolean drawLabels(Tab current, GuiGraphicsExtractor gui)
    {
        final Player player = Minecraft.getInstance().player;
        if (current == Tab.INVENTORY || player == null) return false;
        final Font font = Minecraft.getInstance().font;
        gui.text(font, Component.translatable(current.title), 8, 6, 0xff404040, false);
        switch (current)
        {
            case NUTRITION -> {
                for (int i = 0; i < 5; i++)
                {
                    final Component name = Component.translatable("tfc.enum.nutrient." + SurvivalNutrition.NAMES[i]);
                    gui.text(font, name, 63 - font.width(name), 17 + 11 * i, 0xff404040, false);
                }
            }
            case CALENDAR -> calendar(gui, font, player);
            case CLIMATE -> climate(gui, font, player);
            default -> { }
        }
        return true;
    }

    private static void calendar(GuiGraphicsExtractor gui, Font font, Player player)
    {
        CalendarSystem.clientDate(player).ifPresent(date -> {
            center(gui, font, Component.literal(String.format(Locale.ROOT, "%02d:%02d", date.hour(), date.minute())), 22);
            final var month = net.dries007.tfc.fabric.util.calendar.Month.valueOf(date.month().name());
            final Component monthName = Component.translatable("tfc.enum.month." + date.month().name().toLowerCase(Locale.ROOT));
            final Component dayName = Day.getDayName(date.totalDays(), month, date.day());
            center(gui, font, Component.empty().append(dayName).append(", ").append(monthName).append(" " + date.day() + ", " + date.year()), 33);
            final var birthday = Day.getBirthday(date.totalDays(), month, date.day());
            final int days = date.daysInMonth() - date.day();
            final Component remaining = birthday.<Component>map(value -> value).orElseGet(() -> days == 0
                ? Component.translatable("tfc.tooltip.calendar_last_day_in_month", monthName)
                : Component.translatable(days == 1 ? "tfc.tooltip.calendar_second_last_day_in_month" : "tfc.tooltip.calendar_days_left_in_month", days, monthName));
            center(gui, font, remaining, 44);
            final boolean north = northern(player);
            final java.time.Month localMonth = north ? date.month() : date.month().plus(6);
            center(gui, font, Component.translatable("tfc.enum.season." + localMonth.name().toLowerCase(Locale.ROOT)), 55);
        });
    }

    private static boolean northern(Player player)
    {
        final float scale = SurvivalClimate.snapshot(player).map(SurvivalClimate.Snapshot::hemisphereScale).orElse((float) CalendarDate.TEMPERATURE_SCALE);
        if (!Float.isFinite(scale) || scale <= 0) return true;
        final int span = (int) (scale * 2);
        if (span <= 0 || span > Integer.MAX_VALUE / 2) return true;
        return Math.floorMod(player.blockPosition().getZ() - (int) (scale / 2), span * 2) > span;
    }

    private static void climate(GuiGraphicsExtractor gui, Font font, Player player)
    {
        SurvivalClimate.snapshot(player).ifPresent(data -> {
            final float variance = data.rainfallVariance();
            if (Float.isFinite(variance))
            {
                final var classification = KoppenClimateClassification.classify(data.averageTemperature(), data.averageRainfall(), variance, northern(player));
                center(gui, font, Component.translatable("tfc.enum.koppenclimateclassification." + classification.getSerializedName()), 18);
            }
            final int dark = 0xff404040, blue = 0xff202080;
            gui.text(font, Component.translatable("tfc.tooltip.climate_temperature_name"), 8, 32, dark, false);
            gui.text(font, Component.translatable("tfc.tooltip.climate_temperature_average", temperature(data.averageTemperature())), 44, 32, dark, false);
            gui.text(font, Component.translatable("tfc.tooltip.climate_temperature_now", temperature(data.temperature())), 104, 32, dark, false);
            gui.text(font, Component.translatable("tfc.tooltip.climate_rainfall_name"), 8, 46, blue, false);
            gui.text(font, Component.translatable("tfc.tooltip.climate_rainfall_average", String.format(Locale.ROOT, "%.0f", data.averageRainfall())), 44, 46, blue, false);
            gui.text(font, Component.translatable("tfc.tooltip.climate_rainfall_now", String.format(Locale.ROOT, "%.0f", data.rainfall())), 104, 46, blue, false);
            if (Float.isFinite(variance))
            {
                gui.text(font, Component.translatable("tfc.tooltip.climate_peak_rainfall"), 8, 57, blue, false);
                gui.text(font, Component.translatable(variance > 0 ? "tfc.tooltip.climate_peak_rainfall_july" : "tfc.tooltip.climate_peak_rainfall_january",
                    String.format(Locale.ROOT, "%.0f", data.averageRainfall() * (1 + Math.abs(variance)))), 44, 57, blue, false);
            }
        });
    }

    static Component temperature(float value)
    {
        final float converted = switch (SurvivalHudConfig.climate)
        {
            case CELSIUS -> value;
            case FAHRENHEIT -> value * 1.8f + 32f;
            case KELVIN -> value + 273.15f;
            case RANKINE -> value * 1.8f + 491.67f;
        };
        return Component.translatable("tfc.tooltip.temperature_" + SurvivalHudConfig.climate.name().toLowerCase(Locale.ROOT), String.format(Locale.ROOT, "%.1f", converted));
    }

    private static void center(GuiGraphicsExtractor gui, Font font, Component value, int y)
    {
        gui.text(font, value, (176 - font.width(value)) / 2, y, 0xff404040, false);
    }

    private static void select(InventoryScreen screen, State state, Tab tab)
    {
        if (tab != Tab.INVENTORY && tab != Tab.BOOK && ClientPlayNetworking.canSend(SurvivalInfoMenus.Switch.TYPE))
        {
            SurvivalInfoClient.request(tab);
            return;
        }
        if (tab == Tab.INVENTORY && screen instanceof SurvivalCreativeInventory)
        {
            SurvivalCreativeTabs.returnToCreative();
            return;
        }
        if (tab == Tab.BOOK)
        {
            if (FieldGuide.open != null && Minecraft.getInstance().player != null)
            {
                Minecraft.getInstance().player.closeContainer();
                FieldGuide.open.run();
            }
            return;
        }
        state.current = tab;
        if (tab != Tab.INVENTORY)
        {
            final var book = ((SurvivalRecipeBookAccessor) screen).lfc$recipeBook();
            if (book.isVisible())
            {
                book.setVisible(false);
                screen.updateScreenPositions();
            }
        }
        updateVisibility(screen, state);
    }

    private static void updateVisibility(InventoryScreen screen, State state)
    {
        final boolean custom = state.current != Tab.INVENTORY;
        for (var listener : screen.children())
        {
            if (listener instanceof SlotGroup group)
            {
                for (SlotWidget slot : group.children())
                {
                    final int index = slot.slot().index;
                    applyVisibility(state, slot, custom && (index < 9 || index >= 45));
                }
            }
        }
        for (AbstractWidget widget : Screens.getWidgets(screen))
        {
            if (widget.getClass().getSimpleName().equals("RecipeBookToggleButton")) applyVisibility(state, widget, custom);
        }
    }

    private static void applyVisibility(State state, AbstractWidget widget, boolean hide)
    {
        if (hide)
        {
            state.hidden.putIfAbsent(widget, new Visibility(widget.isVisible(), widget.active));
            widget.setVisible(false);
            widget.active = false;
        }
        else
        {
            final Visibility prior = state.hidden.remove(widget);
            if (prior != null) { widget.setVisible(prior.visible()); widget.active = prior.active(); }
        }
    }

    private static final class TabButton extends Button
    {
        private final InventoryScreen screen;
        private final State state;
        private final Tab tab;

        TabButton(InventoryScreen screen, State state, Tab tab)
        {
            super(0, 0, 24, 22, Component.translatable(tab.title), button -> select(screen, state, tab), DEFAULT_NARRATION);
            this.screen = screen;
            this.state = state;
            this.tab = tab;
        }

        @Override protected void extractContents(GuiGraphicsExtractor gui)
        {
            setX(state.left + 176 + (state.current == tab ? -3 : -2));
            setY(state.top + 4 + tab.ordinal() * 23);
            drawTab(gui, tab, state.current, getX(), getY(), isHovered());
        }
    }

    static void drawTab(GuiGraphicsExtractor gui, Tab tab, Tab current, int x, int y, boolean hovered)
    {
            gui.blit(GuiPipeline.TEXTURED, ICONS, x, y, current == tab ? 24 : 0, 16, 24, 22, 256, 256);
            gui.blit(GuiPipeline.TEXTURED, ICONS, x + 3, y + 3, tab.ordinal() * 16, 0, 16, 16, 256, 256);
            if (hovered && current != tab)
            {
                final var text = new ArrayList<Component>();
                text.add(Component.translatable(tab.title));
                final Player player = Minecraft.getInstance().player;
                if (player != null && tab == Tab.NUTRITION)
                {
                    float sum = 0;
                    final float[] scores = SurvivalNutrition.scores(player);
                    for (float score : scores) sum += score;
                    final float average = scores.length == 0 ? 0 : sum / scores.length;
                    final var color = average < 0.33f ? net.minecraft.ChatFormatting.RED : average < 0.66f
                        ? net.minecraft.ChatFormatting.YELLOW : average < 0.99f ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.GOLD;
                    text.add(Component.translatable("tfc.tooltip.climate_temperature_average",
                        Component.literal(String.format(Locale.ROOT, "%.0f%%", average * 100)).withStyle(color)));
                }
                else if (player != null && tab == Tab.CALENDAR)
                {
                    CalendarSystem.clientDate(player).ifPresent(date -> {
                        final var month = date.month();
                        final String icon = switch (month)
                        {
                            case DECEMBER, JANUARY, FEBRUARY -> "☃ ";
                            case MARCH, APRIL, MAY -> "♧ ";
                            case JUNE, JULY, AUGUST -> "☀ ";
                            default -> "🍂 ";
                        };
                        text.add(Component.literal(icon).append(Component.translatable("tfc.enum.season." + month.name().toLowerCase(Locale.ROOT))));
                        text.add(Component.literal("⌛ " + String.format(Locale.ROOT, "%d:%02d", date.hour(), date.minute())));
                    });
                }
                else if (player != null && tab == Tab.CLIMATE)
                {
                    SurvivalClimate.snapshot(player).ifPresent(data -> {
                        text.add(Component.translatable("tfc.tooltip.climate_rainfall_average", String.format(Locale.ROOT, "%.0f", data.averageRainfall())));
                        text.add(Component.translatable("tfc.tooltip.climate_temperature_average", temperature(data.averageTemperature())));
                    });
                }
                gui.setComponentTooltipForNextFrame(Minecraft.getInstance().font, text, gui.mouseX(), gui.mouseY());
            }
    }

}
