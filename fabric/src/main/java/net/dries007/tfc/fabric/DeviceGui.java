/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.client.fluid.FluidVariantRendering;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.sprite.SpriteId;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

final class DeviceGui
{
    private DeviceGui() {}

    static Component heat(float temperature)
    {
        return FieldGuideBook.heatTemperature(temperature, false).copy().withStyle(FieldGuideBook.heat(temperature).getStyle());
    }

    static Component fluidTooltip(FluidVariant fluid, int amount, int capacity)
    {
        var names = FluidVariantRendering.getTooltip(fluid);
        Component name = names.isEmpty() ? Component.literal(fluid.getFluid().toString()) : names.getFirst();
        return capacity > 0 ? Component.translatable("tfc.tooltip.fluid_units_and_capacity_of", amount, capacity, name)
            : Component.translatable("tfc.tooltip.fluid_units_of", amount, name);
    }

    static int color(FluidVariant fluid)
    {
        if (FluidVariantRendering.getHandler(fluid.getFluid()) == null)
        {
            for (var entry : Liquids.ENTRIES)
                if (fluid.isOf(entry.still()) || fluid.isOf(entry.flowing())) return entry.definition().color();
            for (var entry : PotteryMetalFluids.ENTRIES)
                if (fluid.isOf(entry.still()) || fluid.isOf(entry.flowing())) return PotteryMetalClient.color(entry.name());
            if (Liquids.ownsMilk() && fluid.isOf(Liquids.MILK)) return 0xfffffbe8;
        }
        int color = FluidVariantRendering.getColor(fluid);
        return (color & 0xff000000) == 0 ? color | 0xff000000 : color;
    }

    static void fluid(GuiGraphicsExtractor graphics, FluidVariant fluid, int x, int y, int width, int height)
    {
        if (fluid.isBlank() || width <= 0 || height <= 0) return;
        var client = Minecraft.getInstance();
        var model = client.getModelManager().getFluidStateModelSet().get(fluid.getFluid().defaultFluidState());
        if (model == null || model.stillMaterial() == null) return;
        var sprite = model.stillMaterial().sprite();
        graphics.enableScissor(x, y, x + width, y + height);
        for (int dx = 0; dx < width; dx += 16)
            for (int dy = 0; dy < height; dy += 16)
                graphics.blitSprite(GuiPipeline.TEXTURED, sprite, x + dx, y + dy, 16, 16, color(fluid));
        graphics.disableScissor();
    }

    static void blockTexture(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, int width, int height)
    {
        var sprite = Minecraft.getInstance().getAtlasManager().get(new SpriteId(TextureAtlas.LOCATION_BLOCKS, texture));
        graphics.enableScissor(x, y, x + width, y + height);
        for (int dx = 0; dx < width; dx += 16)
            for (int dy = 0; dy < height; dy += 16)
                graphics.blitSprite(GuiPipeline.TEXTURED, sprite, x + dx, y + dy, 16, 16);
        graphics.disableScissor();
    }
}
