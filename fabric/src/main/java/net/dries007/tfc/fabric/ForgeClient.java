/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

final class ForgeClient extends AbstractContainerScreen<ForgeMenu>
{
    static void register() { final MenuScreens.ScreenConstructor<ForgeMenu, ForgeClient> screen = ForgeClient::new; Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("charcoal_forge"), screen); }
    private ForgeClient(ForgeMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 176, 186); inventoryLabelY = 92; }
    @Override public void extractContents(GuiGraphicsExtractor graphics)
    {
        super.extractContents(graphics);
        int x = graphics.mouseX(), y = graphics.mouseY(), temperature = menu.meters.get(0);
        if (temperature > 0 && x >= leftPos + 8 && x < leftPos + 23 && y >= topPos + 25 && y < topPos + 76)
            graphics.setTooltipForNextFrame(font, DeviceGui.heat(temperature), x, y);
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, LFC.id("textures/gui/charcoal_forge.png"), leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        final int heat = Math.clamp(menu.meters.get(0) * 51 / 1600, 0, 51);
        if (heat > 0) graphics.blit(GuiPipeline.TEXTURED, LFC.id("textures/gui/charcoal_forge.png"), leftPos + 8, topPos + 76 - heat, 176, 0, 15, 5, 256, 256);
    }
}
