/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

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

final class PotteryLargeVesselClient extends AbstractContainerScreen<PotteryLargeVessel.Menu>
{
    private static final Identifier TEXTURE = LFC.id("textures/gui/large_vessel.png");
    static void register()
    {
        VesselTooltipClient.register();
        final MenuScreens.ScreenConstructor<PotteryLargeVessel.Menu, PotteryLargeVesselClient> screen = PotteryLargeVesselClient::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("large_vessel"), screen);
    }
    private PotteryLargeVesselClient(PotteryLargeVessel.Menu menu, Inventory inventory, Component title) { super(menu, inventory, title); }
    @Override protected void init()
    {
        super.init();
        addRenderableWidget(new SealButton());
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics)
    {
        super.extractBackground(graphics);
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor graphics)
    {
        super.extractLabels(graphics);
        if (menu.sealed())
        {
            for (int i = 0; i < 9; i++)
            {
                final var slot = menu.getSlot(i);
                graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x80404040);
            }
        }
    }
    private final class SealButton extends Button
    {
        SealButton()
        {
            super(leftPos + 132, topPos + 35, 20, 20, Component.translatable("tfc.tooltip.seal_barrel"),
                button -> { if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 0); }, DEFAULT_NARRATION);
        }
        @Override protected void extractContents(GuiGraphicsExtractor graphics)
        {
            graphics.blit(GuiPipeline.TEXTURED, TEXTURE, getX(), getY(), 236, menu.sealed() ? 0 : 20, 20, 20, 256, 256);
            if (isHovered() || isFocused()) graphics.setTooltipForNextFrame(Component.translatable(menu.sealed() ? "tfc.tooltip.unseal_barrel" : "tfc.tooltip.seal_barrel"), graphics.mouseX(), graphics.mouseY());
        }
    }
}
