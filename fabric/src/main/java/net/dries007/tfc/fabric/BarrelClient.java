/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

final class BarrelClient extends AbstractContainerScreen<BarrelMenu>
{
    private static final Identifier TEXTURE = LFC.id("textures/gui/barrel.png");
    private Button seal;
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
        seal = addRenderableWidget(Button.builder(Component.literal("S"), button -> {
            if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 0);
        }).bounds(leftPos + 123, topPos + 35, 20, 20).build());
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
        final int fill = Math.clamp(menu.meters.get(0) * 50 / 10000, 0, 50);
        if (fill > 0) graphics.fill(leftPos + 8, topPos + 70 - fill, leftPos + 24, topPos + 70, 0xff4779bb);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos + 7, topPos + 19, 176, 0, 18, 52, 256, 256);
    }
    @Override public void extractContents(GuiGraphicsExtractor graphics)
    {
        seal.setMessage(Component.literal(menu.sealed() ? "U" : "S"));
        seal.setTooltip(Tooltip.create(Component.translatable(menu.sealed() ? "tfc.tooltip.unseal_barrel" : "tfc.tooltip.seal_barrel")));
        super.extractContents(graphics);
        if (graphics.mouseX() >= leftPos + 7 && graphics.mouseX() < leftPos + 25 && graphics.mouseY() >= topPos + 19 && graphics.mouseY() < topPos + 71)
            graphics.setTooltipForNextFrame(font, Component.literal(menu.meters.get(0) + " / 10000 mB"), graphics.mouseX(), graphics.mouseY());
    }
}
