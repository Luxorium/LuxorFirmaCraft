/* Licensed under the EUPL, Version 1.2. */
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

final class FirepitPotClient extends AbstractContainerScreen<FirepitPotMenu>
{
    private static final Identifier TEXTURE = LFC.id("textures/gui/fire_pit_cooking_pot.png");
    static void register()
    {
        MenuScreens.ScreenConstructor<FirepitPotMenu, FirepitPotClient> screen = FirepitPotClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("pot"), screen);
    }
    FirepitPotClient(FirepitPotMenu menu, Inventory inventory, Component title)
    { super(menu, inventory, title, 176, 186); inventoryLabelY = 92; titleLabelX = 48; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        int heat = Math.clamp(menu.meters.get(0) * 51 / 1600, 0, 51);
        if (heat > 0) graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 30, topPos + 76 - heat, 176, 0, 15, 5, 256, 256);
    }
    @Override public void extractContents(GuiGraphicsExtractor graphics)
    {
        super.extractContents(graphics);
        int x = graphics.mouseX(), y = graphics.mouseY(), temperature = menu.meters.get(0);
        if (temperature > 0 && x >= leftPos + 30 && x < leftPos + 45 && y >= topPos + 25 && y < topPos + 76)
            graphics.setTooltipForNextFrame(font, Component.literal(temperature + "°C"), x, y);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor graphics)
    {
        super.extractLabels(graphics);
        graphics.text(font, menu.fluid.get() + " mB", 118, 65, 0xff404040, false);
        if (menu.boiling.get() != 0) graphics.text(font, Component.translatable("tfc.tooltip.pot_boiling"), 57, 81, 0xff404040, false);
        else if (menu.finished.get() != 0) graphics.text(font, Component.translatable("tfc.tooltip.pot_finished"), 57, 81, 0xff404040, false);
    }
}
