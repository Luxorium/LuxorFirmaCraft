/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.player.Player;

final class SurvivalCreativeInventory extends InventoryScreen
{
    private final SurvivalInventoryTabs.Tab initialTab;
    SurvivalCreativeInventory(Player player, SurvivalInventoryTabs.Tab tab)
    {
        super(player);
        initialTab = tab;
    }
    SurvivalInventoryTabs.Tab initialTab() { return initialTab; }
    // Vanilla otherwise immediately replaces InventoryScreen with the creative picker every tick.
    @Override public void containerTick() { }
}
