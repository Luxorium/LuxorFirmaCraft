/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** The original status menus contain the player's 27 inventory slots and nine hotbar slots. */
final class SurvivalInfoMenu extends AbstractContainerMenu
{
    final SurvivalInfoMenus.Page page;
    private final Player owner;
    SurvivalInfoMenu(int id, Inventory inventory, SurvivalInfoMenus.Page page)
    {
        super(SurvivalInfoMenus.typeOf(page), id);
        this.page = page;
        owner = inventory.player;
        addStandardInventorySlots(inventory, 8, 84);
    }
    @Override public boolean stillValid(Player player) { return player == owner; }
    @Override public ItemStack quickMoveStack(Player player, int index)
    {
        if (!stillValid(player) || index < 0 || index >= 36) return ItemStack.EMPTY;
        final Slot slot = getSlot(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        final ItemStack stack = slot.getItem(), original = stack.copy();
        if (!(index < 27 ? moveItemStackTo(stack, 27, 36, false) : moveItemStackTo(stack, 0, 27, false))) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
