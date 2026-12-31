/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.Registry;

final class SurvivalInfoClient
{
    private record Pending(int containerId, SurvivalInventoryTabs.Tab tab) {}
    private static Pending pending;

    static void register()
    {
        screen("calendar", SurvivalInfoScreen::new);
        screen("nutrition", SurvivalInfoScreen::new);
        screen("climate", SurvivalInfoScreen::new);
        ClientPlayNetworking.registerGlobalReceiver(SurvivalInfoMenus.Return.TYPE, (message, context) ->
            context.client().execute(() -> returnToTab(message)));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> pending = null);
    }

    /** Registries reject one value under several names, so every menu supplies its own constructor. */
    private static void screen(String name, MenuScreens.ScreenConstructor<SurvivalInfoMenu, SurvivalInfoScreen> constructor)
    {
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id(name), constructor);
    }

    static void request(SurvivalInventoryTabs.Tab tab)
    {
        final Minecraft client = Minecraft.getInstance();
        if (client.player == null || !ClientPlayNetworking.canSend(SurvivalInfoMenus.Switch.TYPE)) return;
        int containerId = client.player.containerMenu.containerId;
        pending = (tab == SurvivalInventoryTabs.Tab.INVENTORY || tab == SurvivalInventoryTabs.Tab.BOOK)
            && client.player.containerMenu instanceof SurvivalInfoMenu ? new Pending(containerId, tab) : null;
        ClientPlayNetworking.send(new SurvivalInfoMenus.Switch(containerId, tab.ordinal()));
    }

    private static void returnToTab(SurvivalInfoMenus.Return message)
    {
        final Pending requested = pending;
        pending = null;
        final Minecraft client = Minecraft.getInstance();
        if (requested == null || requested.containerId() != message.containerId() || requested.tab().ordinal() != message.page()
            || client.player == null || client.gui.screen() != null || client.player.containerMenu != client.player.inventoryMenu) return;
        if (requested.tab() == SurvivalInventoryTabs.Tab.BOOK)
        {
            if (FieldGuide.open != null) FieldGuide.open.run();
        }
        else if (client.player.isCreative() && SurvivalHudConfig.creativeTabs) SurvivalCreativeTabs.returnToCreative();
        else client.gui.setScreen(new InventoryScreen(client.player));
    }
    private SurvivalInfoClient() {}
}
