/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

final class FirepitClient extends AbstractContainerScreen<FirepitMenu>
{
    private static final Identifier TEXTURE = LFC.id("textures/gui/fire_pit.png");

    static void register()
    {
        final MenuScreens.ScreenConstructor<FirepitMenu, FirepitClient> screen = FirepitClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("firepit"), screen);
    }

    private FirepitClient(FirepitMenu menu, Inventory inventory, Component title)
    {
        super(menu, inventory, title, 176, 186);
        inventoryLabelY = 92;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        final int heat = Math.clamp(menu.meters.get(0) * 51 / 1600, 0, 51);
        if (heat > 0) graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 30, topPos + 76 - heat, 176, 0, 15, 5, 256, 256);
    }

    @Override
    public void extractContents(GuiGraphicsExtractor graphics)
    {
        super.extractContents(graphics);
        final int mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
        final int temperature = menu.meters.get(0);
        if (temperature > 0 && mouseX >= leftPos + 30 && mouseX < leftPos + 45
            && mouseY >= topPos + 25 && mouseY < topPos + 76)
        {
            final Component tooltip = FieldGuideBook.heatTemperature(temperature, false);
            graphics.setTooltipForNextFrame(font, tooltip.copy().withStyle(FieldGuideBook.heat(temperature).getStyle()), mouseX, mouseY);
        }
    }

}
