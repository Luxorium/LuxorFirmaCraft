/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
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

final class SaladClient extends AbstractContainerScreen<SaladMenu>
{
    private static final Identifier TEXTURE = LFC.id("textures/gui/salad.png");
    static void register()
    {
        MenuScreens.ScreenConstructor<SaladMenu, SaladClient> screen = SaladClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("salad"), screen);
    }
    SaladClient(SaladMenu menu, Inventory inventory, Component title) { super(menu, inventory, title, 176, 166); }
    @Override public void extractBackground(GuiGraphicsExtractor gui)
    {
        super.extractBackground(gui);
        gui.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
    }
}
