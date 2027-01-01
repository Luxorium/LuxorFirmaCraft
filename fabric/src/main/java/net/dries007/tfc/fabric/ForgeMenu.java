/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class ForgeMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<ForgeMenu, BlockPos> TYPE = new ExtendedMenuType<>(ForgeMenu::new, BlockPos.STREAM_CODEC);
    final SimpleContainerData meters;
    private final ForgeData data;
    private final BlockPos pos;
    static void register() { Registry.register(BuiltInRegistries.MENU, LFC.id("charcoal_forge"), TYPE); }
    static void open(ServerPlayer player, ForgeData data)
    {
        player.openMenu(new ExtendedMenuProvider<BlockPos>() {
            @Override public BlockPos getScreenOpeningData(ServerPlayer viewer) { return data.getBlockPos(); }
            @Override public Component getDisplayName() { return Component.translatable("block.tfc.charcoal_forge"); }
            @Override public ForgeMenu createMenu(int id, Inventory inventory, Player viewer) { return new ForgeMenu(id, inventory, data.getBlockPos(), data); }
        });
    }
    private ForgeMenu(int id, Inventory inventory, BlockPos pos) { this(id, inventory, pos, null); }
    private ForgeMenu(int id, Inventory inventory, BlockPos pos, ForgeData data)
    {
        super(TYPE, id); this.pos = pos; this.data = data;
        final Container items = data == null ? new SimpleContainer(ForgeData.SIZE) : data;
        meters = data == null ? new SimpleContainerData(1) : data.meters;
        addDataSlots(meters);
        final int[] fx = {80, 98, 62, 116, 44}, fy = {70, 52, 52, 34, 34};
        final int[] ix = {80, 98, 62, 116, 44}, iy = {52, 34, 34, 16, 16};
        for (int i = 0; i < ForgeData.SIZE; i++)
        {
            final int slot = i;
            final int x = i < 5 ? fx[i] : i < 10 ? ix[i-5] : 152;
            final int y = i < 5 ? fy[i] : i < 10 ? iy[i-5] : 16 + 18 * (i-10);
            addSlot(new Slot(items, i, x, y, Slot.Section.INPUT) {
                @Override public int getMaxStackSize() { return 1; }
                @Override public boolean mayPlace(ItemStack stack) { return data == null || data.canPlaceItem(slot, stack); }
            });
        }
        addStandardInventorySlots(inventory, 8, 104);
    }
    @Override public boolean stillValid(Player player) { return data == null || !data.isRemoved() && player.level().getBlockEntity(pos) == data && player.isWithinBlockInteractionRange(pos, 4); }
    @Override public ItemStack quickMoveStack(Player player, int index)
    {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        final Slot slot = getSlot(index); final ItemStack stack = slot.getItem();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        final ItemStack copy = stack.copy();
        if (index < ForgeData.SIZE) { if (!moveItemStackTo(stack, ForgeData.SIZE, slots.size(), false)) return ItemStack.EMPTY; }
        else if (!moveItemStackTo(stack, 10, 14, false) && !moveItemStackTo(stack, 0, 10, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack); return copy;
    }
}
