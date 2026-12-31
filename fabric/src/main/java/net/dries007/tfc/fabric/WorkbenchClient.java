/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.Registry;

final class WorkbenchClient
{
    static void register()
    {
        MenuScreens.ScreenConstructor<net.minecraft.world.inventory.CraftingMenu, CraftingScreen> screen = CraftingScreen::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, LFC.id("workbench"), screen);
    }
    private WorkbenchClient() {}
}
