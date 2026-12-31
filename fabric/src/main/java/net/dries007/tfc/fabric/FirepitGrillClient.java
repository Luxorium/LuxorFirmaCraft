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

final class FirepitGrillClient extends AbstractContainerScreen<FirepitGrillMenu>
{
    private static final Identifier TEXTURE = LFC.id("textures/gui/fire_pit_grill.png");
    static void register()
    {
        MenuScreens.ScreenConstructor<FirepitGrillMenu, FirepitGrillClient> screen = FirepitGrillClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("grill"), screen);
    }
    FirepitGrillClient(FirepitGrillMenu menu, Inventory inventory, Component title)
    { super(menu, inventory, title, 176, 186); inventoryLabelY = 92; titleLabelX = 48; }
    @Override public void extractContents(GuiGraphicsExtractor graphics)
    {
        super.extractContents(graphics);
        int x = graphics.mouseX(), y = graphics.mouseY(), temperature = menu.meters.get(0);
        if (temperature > 0 && x >= leftPos + 30 && x < leftPos + 45 && y >= topPos + 25 && y < topPos + 76)
            graphics.setTooltipForNextFrame(font, Component.literal(temperature + "°C"), x, y);
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        int heat = Math.clamp(menu.meters.get(0) * 51 / 1600, 0, 51);
        if (heat > 0) graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 30, topPos + 76 - heat, 176, 0, 15, 5, 256, 256);
    }
}
