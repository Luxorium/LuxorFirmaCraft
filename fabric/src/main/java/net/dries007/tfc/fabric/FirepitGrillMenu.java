/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.dries007.tfc.fabric.util.data.Fuel;

final class FirepitGrillMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<FirepitGrillMenu, BlockPos> TYPE = new ExtendedMenuType<>(FirepitGrillMenu::new, BlockPos.STREAM_CODEC);
    private final BlockPos pos;
    private final FirepitGrillData grill;
    final SimpleContainerData meters;
    static void register() { Registry.register(BuiltInRegistries.MENU, LFC.id("grill"), TYPE); }
    static void open(ServerPlayer player, FirepitGrillData grill)
    {
        player.openMenu(new ExtendedMenuProvider<BlockPos>() {
            @Override public BlockPos getScreenOpeningData(ServerPlayer viewer) { return grill.getBlockPos(); }
            @Override public Component getDisplayName() { return grill.displayName(); }
            @Override public FirepitGrillMenu createMenu(int id, Inventory inventory, Player viewer) { return new FirepitGrillMenu(id, inventory, grill.getBlockPos(), grill); }
        });
    }
    private FirepitGrillMenu(int id, Inventory inventory, BlockPos pos) { this(id, inventory, pos, null); }
    private FirepitGrillMenu(int id, Inventory inventory, BlockPos pos, FirepitGrillData grill)
    {
        super(TYPE, id); this.pos = pos; this.grill = grill;
        SimpleContainer items = grill == null ? new SimpleContainer(9) : grill.inventory;
        meters = grill == null ? new SimpleContainerData(3) : grill.meters;
        addDataSlots(meters);
        for (int i = 0; i < 4; i++)
        {
            final int slot = i;
            addSlot(new Slot(items, i, 8, 70 - 18 * i, Slot.Section.FUEL) {
                @Override public boolean mayPlace(ItemStack stack) { return (grill == null || !grill.reserved(slot)) && Fuel.get(stack) != null && stack.is(Firepit.FUEL); }
                @Override public int getMaxStackSize() { return 1; }
            });
        }
        for (int i = 4; i < 9; i++)
        {
            final int slot = i;
            addSlot(new Slot(items, i, 62 + (i - 4) * 18, 20, Slot.Section.INPUT) {
                @Override public boolean mayPlace(ItemStack stack) { return (grill == null || !grill.reserved(slot)) && (inventory.player.level().isClientSide() || inventory.player.level() instanceof net.minecraft.server.level.ServerLevel server && FirepitGrillData.accepts(server, stack)); }
                @Override public int getMaxStackSize() { return 1; }
            });
        }
        addStandardInventorySlots(inventory, 8, 104);
    }
    @Override public boolean stillValid(Player player)
    { return grill == null || !grill.isRemoved() && player.level().getBlockEntity(pos) == grill && player.isWithinBlockInteractionRange(pos, 4); }
    @Override public ItemStack quickMoveStack(Player player, int index)
    {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = getSlot(index); ItemStack stack = slot.getItem();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack original = stack.copy();
        if (index < 9) { if (!moveItemStackTo(stack, 9, slots.size(), false)) return ItemStack.EMPTY; }
        else if (getSlot(0).mayPlace(stack)) { if (!moveItemStackTo(stack, 0, 4, false)) return ItemStack.EMPTY; }
        else if (!getSlot(4).mayPlace(stack) || !moveItemStackTo(stack, 4, 9, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack); return original;
    }
}
