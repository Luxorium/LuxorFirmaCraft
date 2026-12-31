/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Native container screen for the three player information tabs. */
final class SurvivalInfoScreen extends AbstractContainerScreen<SurvivalInfoMenu>
{
    private final SurvivalInventoryTabs.Tab current;
    SurvivalInfoScreen(SurvivalInfoMenu menu, Inventory inventory, Component title)
    {
        super(menu, inventory, title, 176, 166);
        current = SurvivalInventoryTabs.Tab.values()[menu.page.ordinal()];
    }
    @Override protected void init()
    {
        super.init();
        for (SurvivalInventoryTabs.Tab tab : SurvivalInventoryTabs.Tab.values())
            if (tab != SurvivalInventoryTabs.Tab.BOOK || SurvivalHudConfig.guideTab) addRenderableWidget(new TabButton(tab));
    }
    @Override public void extractBackground(GuiGraphicsExtractor gui)
    {
        super.extractBackground(gui);
        SurvivalInventoryTabs.drawBackground(current, gui, leftPos, topPos);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor gui)
    {
        SurvivalInventoryTabs.drawLabels(current, gui);
    }
    @Override public boolean keyPressed(KeyEvent event)
    {
        if (SurvivalInventoryTabs.matchesStackFood(event) && ClientPlayNetworking.canSend(SurvivalInfoMenus.Stack.TYPE))
        {
            final double x = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
            final double y = minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
            for (var child : children())
                if (child instanceof SlotGroup group)
                    for (SlotWidget slot : group.children())
                        if (slot.isVisible() && slot.isActive() && x >= slot.getX() && x < slot.getX() + slot.getWidth()
                            && y >= slot.getY() && y < slot.getY() + slot.getHeight())
                        {
                            ClientPlayNetworking.send(new SurvivalInfoMenus.Stack(menu.containerId, slot.slot().index));
                            return true;
                        }
        }
        return super.keyPressed(event);
    }
    private final class TabButton extends Button
    {
        private final SurvivalInventoryTabs.Tab tab;
        TabButton(SurvivalInventoryTabs.Tab tab)
        {
            super(leftPos + 176 + (tab == current ? -3 : -2), topPos + 4 + tab.ordinal() * 23, 24, 22,
                Component.translatable(tab.title), button -> { if (tab != current) SurvivalInfoClient.request(tab); }, DEFAULT_NARRATION);
            this.tab = tab;
        }
        @Override protected void extractContents(GuiGraphicsExtractor gui)
        {
            SurvivalInventoryTabs.drawTab(gui, tab, current, getX(), getY(), isHovered());
        }
    }
}
