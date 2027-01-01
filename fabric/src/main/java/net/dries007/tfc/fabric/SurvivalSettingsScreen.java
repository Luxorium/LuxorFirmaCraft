/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.dries007.tfc.config.HealthDisplayStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class SurvivalSettingsScreen extends Screen
{
    private record Option(String key, Supplier<String> value, Runnable change) {}
    private final Screen parent;
    private final List<Option> options = new ArrayList<>();

    SurvivalSettingsScreen(Screen parent)
    {
        super(Component.translatable("tfc.configuration.display"));
        this.parent = parent;
        options.add(new Option("enableHealthBar", () -> onOff(SurvivalHudConfig.health), () -> SurvivalHudConfig.health = !SurvivalHudConfig.health));
        options.add(new Option("enableHungerBar", () -> onOff(SurvivalHudConfig.hunger), () -> SurvivalHudConfig.hunger = !SurvivalHudConfig.hunger));
        options.add(new Option("enableThirstBar", () -> onOff(SurvivalHudConfig.thirst), () -> SurvivalHudConfig.thirst = !SurvivalHudConfig.thirst));
        options.add(new Option("enableExperienceBar", () -> onOff(SurvivalHudConfig.experience), () -> SurvivalHudConfig.experience = !SurvivalHudConfig.experience));
        options.add(new Option("enableInkSplatter", () -> onOff(SurvivalHudConfig.ink), () -> SurvivalHudConfig.ink = !SurvivalHudConfig.ink));
        options.add(new Option("showGuideBookTabInInventory", () -> onOff(SurvivalHudConfig.guideTab), () -> SurvivalHudConfig.guideTab = !SurvivalHudConfig.guideTab));
        options.add(new Option("showGuideBookLinksAlways", () -> onOff(SurvivalHudConfig.guideLinks), () -> SurvivalHudConfig.guideLinks = !SurvivalHudConfig.guideLinks));
        options.add(new Option("enableTabsInCreative", () -> onOff(SurvivalHudConfig.creativeTabs), () -> SurvivalHudConfig.creativeTabs = !SurvivalHudConfig.creativeTabs));
        options.add(new Option("showHoeOverlaysOnlyWhenShifting", () -> onOff(SurvivalHudConfig.hoeShiftOnly), () -> SurvivalHudConfig.hoeShiftOnly = !SurvivalHudConfig.hoeShiftOnly));
        options.add(new Option("healthDisplayStyle", () -> SurvivalHudConfig.healthStyle.name(), () -> SurvivalHudConfig.healthStyle = next(SurvivalHudConfig.healthStyle, HealthDisplayStyle.values())));
        options.add(new Option("disabledExperienceBarStyle", () -> SurvivalHudConfig.experienceLayout.name(), () -> SurvivalHudConfig.experienceLayout = next(SurvivalHudConfig.experienceLayout, SurvivalHudConfig.ExperienceLayout.values())));
        options.add(new Option("foodExpiryTooltipStyle", () -> SurvivalHudConfig.foodExpiry.name(), () -> SurvivalHudConfig.foodExpiry = next(SurvivalHudConfig.foodExpiry, SurvivalHudConfig.FoodExpiryStyle.values())));
        options.add(new Option("climateTooltipStyle", () -> SurvivalHudConfig.climate.name(), () -> SurvivalHudConfig.climate = next(SurvivalHudConfig.climate, SurvivalHudConfig.ClimateStyle.values())));
        options.add(new Option("heatTooltipStyle", () -> SurvivalHudConfig.heat.name(), () -> SurvivalHudConfig.heat = next(SurvivalHudConfig.heat, SurvivalHudConfig.HeatStyle.values())));
        options.add(new Option("timeDeltaTooltipStyle", () -> SurvivalHudConfig.timeDelta.name(), () -> SurvivalHudConfig.timeDelta = next(SurvivalHudConfig.timeDelta, SurvivalHudConfig.TimeDeltaStyle.values())));
    }

    private static String onOff(boolean enabled) { return Component.translatable(enabled ? "options.on" : "options.off").getString(); }
    private static <T extends Enum<T>> T next(T value, T[] values) { return values[(value.ordinal() + 1) % values.length]; }
    private static Component label(Option option) { return Component.translatable("tfc.config.client." + option.key()).append(": " + option.value().get()); }

    @Override protected void init()
    {
        final int rows = Math.ceilDiv(options.size(), 2);
        final int columnWidth = Math.min(150, (width - 24) / 2);
        final int startX = (width - 2 * columnWidth - 8) / 2;
        final int startY = Math.max(28, (height - rows * 22 - 50) / 2 + 20);
        for (int i = 0; i < options.size(); i++)
        {
            final Option option = options.get(i);
            final int x = startX + (i % 2) * (columnWidth + 8), y = startY + (i / 2) * 22;
            final Button button = Button.builder(label(option), clicked -> {
                option.change().run();
                clicked.setMessage(label(option));
                SurvivalHudConfig.save(option.key());
            }).bounds(x, y, columnWidth, 20).tooltip(Tooltip.create(Component.translatable("tfc.config.client." + option.key()))).build();
            addRenderableWidget(button);
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), ignored -> onClose())
            .bounds(width / 2 - 60, Math.min(height - 25, startY + rows * 22 + 8), 120, 20).build());
    }

    @Override public void onClose() { Minecraft.getInstance().gui.setScreen(parent); }
    @Override public void extractRenderState(GuiGraphicsExtractor gui)
    {
        gui.centeredText(font, title, width / 2, Math.max(10, (height - Math.ceilDiv(options.size(), 2) * 22 - 50) / 2 + 4), 0xffffffff);
        super.extractRenderState(gui);
    }
}
