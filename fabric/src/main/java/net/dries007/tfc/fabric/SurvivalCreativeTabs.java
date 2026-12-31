/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.dries007.tfc.fabric.mixin.SurvivalContainerPositionAccessor;

final class SurvivalCreativeTabs
{
    private static final Identifier ICONS = LFC.id("textures/gui/icons.png");

    static void register()
    {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof CreativeModeInventoryScreen creative) || client.player == null || !SurvivalHudConfig.creativeTabs) return;
            for (SurvivalInventoryTabs.Tab tab : SurvivalInventoryTabs.Tab.values())
            {
                if (tab == SurvivalInventoryTabs.Tab.BOOK && !SurvivalHudConfig.guideTab) continue;
                Screens.getWidgets(screen).add(new TabButton(creative, tab));
            }
        });
    }

    static void returnToCreative()
    {
        final Minecraft client = Minecraft.getInstance();
        if (client.player != null) client.gui.setScreen(new CreativeModeInventoryScreen(client.player,
            client.player.connection.enabledFeatures(), client.options.operatorItemsTab().get()));
    }

    private static void select(SurvivalInventoryTabs.Tab tab)
    {
        final Minecraft client = Minecraft.getInstance();
        if (client.player == null || tab == SurvivalInventoryTabs.Tab.INVENTORY) return;
        if (tab != SurvivalInventoryTabs.Tab.BOOK && ClientPlayNetworking.canSend(SurvivalInfoMenus.Switch.TYPE))
        {
            SurvivalInfoClient.request(tab);
            return;
        }
        if (tab == SurvivalInventoryTabs.Tab.BOOK)
        {
            if (FieldGuide.open != null) { client.player.closeContainer(); FieldGuide.open.run(); }
        }
        else client.gui.setScreen(new SurvivalCreativeInventory(client.player, tab));
    }

    private static final class TabButton extends Button
    {
        private final CreativeModeInventoryScreen screen;
        private final SurvivalInventoryTabs.Tab tab;
        TabButton(CreativeModeInventoryScreen screen, SurvivalInventoryTabs.Tab tab)
        {
            super(0, 0, 24, 22, Component.translatable(tab.title), ignored -> select(tab), DEFAULT_NARRATION);
            this.screen = screen;
            this.tab = tab;
        }
        @Override protected void extractContents(GuiGraphicsExtractor gui)
        {
            final SurvivalContainerPositionAccessor position = (SurvivalContainerPositionAccessor) screen;
            setX(position.lfc$left() + 195 - (tab == SurvivalInventoryTabs.Tab.INVENTORY ? 3 : 2));
            setY(position.lfc$top() + 4 + tab.ordinal() * 23);
            gui.blit(GuiPipeline.TEXTURED, ICONS, getX(), getY(), tab == SurvivalInventoryTabs.Tab.INVENTORY ? 24 : 0, 16, 24, 22, 256, 256);
            gui.blit(GuiPipeline.TEXTURED, ICONS, getX() + 3, getY() + 3, tab.ordinal() * 16, 0, 16, 16, 256, 256);
            if (isHovered() && tab != SurvivalInventoryTabs.Tab.INVENTORY)
                gui.setTooltipForNextFrame(getMessage(), gui.mouseX(), gui.mouseY());
        }
    }
}
