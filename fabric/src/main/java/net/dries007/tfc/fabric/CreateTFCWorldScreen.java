/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** The original TFC preset editor, adapted to Fabric's world creation context. */
public final class CreateTFCWorldScreen extends Screen
{
    private static OptionInstance<Double> constOption(String caption, double defaultValue)
    {
        return new OptionInstance<>(caption, OptionInstance.noTooltip(),
            (text, value) -> value > 0.49 && value < 0.51
                ? Options.genericValueLabel(text, CommonComponents.OPTION_OFF)
                : Component.translatable("options.percent_value", text, (int) ((value - 0.5) * 200.0)),
            OptionInstance.UnitDouble.INSTANCE, (1.0 + defaultValue) * 0.5, value -> {});
    }

    private static OptionInstance<Double> pctOption(String caption, double defaultValue)
    {
        return new OptionInstance<>(caption, OptionInstance.noTooltip(),
            (text, value) -> Component.translatable("options.percent_value", text, (int) ((value - 0.5) * 200.0)),
            OptionInstance.UnitDouble.INSTANCE, defaultValue, value -> {});
    }

    private static OptionInstance<Integer> kmOption(String caption, int min, int max, int defaultValue)
    {
        return new OptionInstance<>(caption, OptionInstance.cachedConstantTooltip(Component.translatable(caption + ".tooltip")),
            (text, value) -> Options.genericValueLabel(text, Component.translatable("tfc.settings.km", String.format("%.1f", value / 1000.0))),
            new OptionInstance.IntRange(min, max), defaultValue, value -> {});
    }

    private final CreateWorldScreen parent;
    private final GeologySettings initial;
    private final OptionInstance<Boolean> flatBedrock, finiteContinents;
    private final OptionInstance<Integer> spawnDistance, spawnCenterX, spawnCenterZ, temperatureScale, rainfallScale;
    private final OptionInstance<Double> temperatureConstant, rainfallConstant, continentalness, grassDensity;

    public CreateTFCWorldScreen(CreateWorldScreen parent, WorldCreationContext context)
    {
        super(Component.translatable("tfc.tooltip.create_world.title"));
        this.parent = parent;
        final TFCChunkGenerator generator = (TFCChunkGenerator) context.selectedDimensions().overworld();
        initial = generator.worldSettings().orElseGet(() -> GeologySettings.CODEC.parse(
            context.worldgenLoadContext().createSerializationContext(JsonOps.INSTANCE), GeologyRegion.SETTINGS).getOrThrow());
        flatBedrock = OptionInstance.createBoolean("tfc.create_world.flat_bedrock", initial.flatBedrock(), value -> {});
        spawnDistance = kmOption("tfc.create_world.spawn_distance", 100, 20_000, initial.spawnDistance());
        spawnCenterX = kmOption("tfc.create_world.spawn_center_x", -20_000, 20_000, initial.spawnCenterX());
        spawnCenterZ = kmOption("tfc.create_world.spawn_center_z", -20_000, 20_000, initial.spawnCenterZ());
        temperatureScale = kmOption("tfc.create_world.temperature_scale", 0, 40_000, initial.temperatureScale());
        rainfallScale = kmOption("tfc.create_world.rainfall_scale", 0, 40_000, initial.rainfallScale());
        temperatureConstant = constOption("tfc.create_world.temperature_constant", initial.temperatureScale() == 0 ? initial.temperatureConstant() : 0);
        rainfallConstant = constOption("tfc.create_world.rainfall_constant", initial.rainfallScale() == 0 ? initial.rainfallConstant() : 0);
        continentalness = pctOption("tfc.create_world.continentalness", initial.continentalness());
        grassDensity = pctOption("tfc.create_world.grass_density", initial.grassDensity());
        finiteContinents = OptionInstance.createBoolean("tfc.create_world.finite_continents", initial.finiteContinents(), value -> {});
    }

    @Override
    public void onClose()
    {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics)
    {
        super.extractRenderState(graphics);
        graphics.centeredText(font, title, width / 2, 4, 0xffffffff);
    }

    @Override
    protected void init()
    {
        final GridLayout grid = new GridLayout();
        grid.defaultCellSetting().padding(4, 4, 4, 0);
        final GridLayout.RowHelper builder = grid.createRowHelper(2);
        builder.addChild(smallButton(flatBedrock));
        builder.addChild(smallButton(spawnDistance));
        builder.addChild(smallButton(spawnCenterX));
        builder.addChild(smallButton(spawnCenterZ));
        builder.addChild(smallButton(temperatureScale));
        builder.addChild(smallButton(rainfallScale));
        builder.addChild(smallButton(temperatureConstant));
        builder.addChild(smallButton(rainfallConstant));
        builder.addChild(smallButton(continentalness));
        builder.addChild(smallButton(grassDensity));
        builder.addChild(smallButton(finiteContinents));
        final int buttonWidth = Math.min(400, Math.max(200, width - 24));
        builder.addChild(Button.builder(CommonComponents.GUI_DONE, button -> {
            applySettings();
            minecraft.gui.setScreen(parent);
        }).width(buttonWidth).build(), 2);
        builder.addChild(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose()).width(buttonWidth).build(), 2);
        grid.arrangeElements();
        FrameLayout.alignInRectangle(grid, 0, 0, width, height, 0.5f, 0.5f);
        grid.visitWidgets(this::addRenderableWidget);
    }

    private AbstractWidget smallButton(OptionInstance<?> option)
    {
        return option.createButton(Minecraft.getInstance().options, 0, 0, Math.min(200, Math.max(100, (width - 24) / 2)));
    }

    private void applySettings()
    {
        final GeologySettings settings = new GeologySettings(flatBedrock.get(), spawnDistance.get(), spawnCenterX.get(), spawnCenterZ.get(),
            0.49 < temperatureConstant.get() && temperatureConstant.get() < 0.51 ? temperatureScale.get() : 0,
            (float) (temperatureConstant.get() * 2.0 - 1.0),
            0.49 < rainfallConstant.get() && rainfallConstant.get() < 0.51 ? rainfallScale.get() : 0,
            (float) (rainfallConstant.get() * 2.0 - 1.0), initial.rockLayerSettings(),
            continentalness.get().floatValue(), grassDensity.get().floatValue(), finiteContinents.get());
        parent.getUiState().updateDimensions((registries, dimensions) -> {
            if (!(dimensions.overworld() instanceof TFCChunkGenerator generator)) return dimensions;
            return dimensions.replaceOverworldGenerator(registries, generator.withSettings(settings));
        });
    }
}
