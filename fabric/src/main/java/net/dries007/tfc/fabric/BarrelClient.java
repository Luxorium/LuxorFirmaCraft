/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

final class BarrelClient extends AbstractContainerScreen<BarrelMenu>
{
    private static final Identifier TEXTURE = LFC.id("textures/gui/barrel.png");
    static void register()
    {
        final MenuScreens.ScreenConstructor<BarrelMenu, BarrelClient> screen = BarrelClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("barrel"), screen);
    }
    private BarrelClient(BarrelMenu menu, Inventory inventory, Component title)
    {
        super(menu, inventory, title, 176, 178);
        inventoryLabelY = 84;
    }
    @Override protected void init()
    {
        super.init();
        addRenderableWidget(new SealButton());
    }
    private BarrelData data()
    {
        return minecraft.level != null && minecraft.level.getBlockEntity(menu.pos) instanceof BarrelData barrel ? barrel : null;
    }
    private FluidVariant fluid()
    {
        var data = data();
        return data == null ? FluidVariant.blank() : data.clientFluid();
    }
    @Override protected void extractLabels(GuiGraphicsExtractor graphics)
    {
        super.extractLabels(graphics);
        var data = data();
        if (!menu.sealed() || data == null) return;
        var recipe = data.clientRecipe();
        if (recipe != null)
        {
            var text = Component.translatable("tfc.recipe.barrel." + recipe.getNamespace() + "." + recipe.getPath().replace('/', '.'));
            if (font.width(text) > 100)
            {
                int line = 0;
                for (var part : font.split(text, 100))
                    graphics.text(font, part, 70 + Math.floorDiv(100 - font.width(part), 2), titleLabelY + line++ * font.lineHeight, 0xff404040, false);
            }
            else graphics.text(font, text, 70 + Math.floorDiv(100 - font.width(text), 2), 61, 0xff404040, false);
        }
        var date = data.clientSealDate();
        if (date != null)
        {
            var text = Component.translatable("tfc.tooltip.calendar_hour_minute_month_day_year",
                String.format(java.util.Locale.ROOT, "%d:%02d", date.hour(), date.minute()),
                Component.translatable("tfc.enum.month." + date.month().name().toLowerCase(java.util.Locale.ROOT)), date.day(), date.year());
            graphics.text(font, text, imageWidth / 2 - font.width(text) / 2, 74, 0xff404040, false);
        }
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        final int fill = Math.clamp(menu.amount() * 50L / Math.max(1, TFCConfig.CLIENT_SERVER.barrelCapacity.get()), 0, 50);
        DeviceGui.fluid(graphics, fluid(), leftPos + 8, topPos + 70 - fill, 16, fill);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 7, topPos + 19, 176, 0, 18, 52, 256, 256);
    }
    @Override public void extractContents(GuiGraphicsExtractor graphics)
    {
        super.extractContents(graphics);
        if (menu.sealed())
        {
            graphics.nextStratum();
            for (int i = 0; i < 3; i++)
            {
                var slot = menu.getSlot(i);
                graphics.fill(leftPos + slot.x, topPos + slot.y, leftPos + slot.x + 16, topPos + slot.y + 16, 0x80404040);
            }
        }
        int x = graphics.mouseX(), y = graphics.mouseY();
        var fluid = fluid();
        if (!fluid.isBlank() && x >= leftPos + 7 && x < leftPos + 25 && y >= topPos + 19 && y < topPos + 71)
        {
            graphics.setTooltipForNextFrame(font, DeviceGui.fluidTooltip(fluid, menu.amount(), 0), x, y);
        }
    }
    private final class SealButton extends Button
    {
        SealButton()
        {
            super(leftPos + 123, topPos + 35, 20, 20, Component.translatable("tfc.tooltip.seal_barrel"),
                button -> { if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 0); }, DEFAULT_NARRATION);
        }
        @Override protected void extractContents(GuiGraphicsExtractor graphics)
        {
            var text = Component.translatable(menu.sealed() ? "tfc.tooltip.unseal_barrel" : "tfc.tooltip.seal_barrel");
            setMessage(text);
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, getX(), getY(), 236, menu.sealed() ? 0 : 20, 20, 20, 256, 256);
            if (isHovered() || isFocused()) graphics.setTooltipForNextFrame(text, graphics.mouseX(), graphics.mouseY());
        }
    }
}
