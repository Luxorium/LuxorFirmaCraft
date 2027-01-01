/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.dries007.tfc.fabric.util.data.Fuel;

final class FirepitPotMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<FirepitPotMenu, BlockPos> TYPE = new ExtendedMenuType<>(FirepitPotMenu::new, BlockPos.STREAM_CODEC);
    private final BlockPos pos;
    private final FirepitPotData pot;
    final SimpleContainerData meters;
    final DataSlot locked, fluid, boiling, finished;
    static void register() { Registry.register(BuiltInRegistries.MENU, LFC.id("pot"), TYPE); }
    /** The fluid that the client can see in the pot. */
    net.minecraft.world.level.material.Fluid visibleFluid(net.minecraft.world.level.Level level)
    { return level.getBlockEntity(pos) instanceof FirepitPotData data ? data.visualFluid().getFluid() : net.minecraft.world.level.material.Fluids.EMPTY; }
    static void open(ServerPlayer player, FirepitPotData pot)
    {
        player.openMenu(new ExtendedMenuProvider<BlockPos>() {
            @Override public BlockPos getScreenOpeningData(ServerPlayer viewer) { return pot.getBlockPos(); }
            @Override public Component getDisplayName() { return pot.displayName(); }
            @Override public FirepitPotMenu createMenu(int id, Inventory inventory, Player viewer) { return new FirepitPotMenu(id, inventory, pot.getBlockPos(), pot); }
        });
    }
    private FirepitPotMenu(int id, Inventory inventory, BlockPos pos) { this(id, inventory, pos, null); }
    private FirepitPotMenu(int id, Inventory inventory, BlockPos pos, FirepitPotData pot)
    {
        super(TYPE, id); this.pos = pos; this.pot = pot;
        SimpleContainer items = pot == null ? new SimpleContainer(9) : pot.inventory;
        meters = pot == null ? new SimpleContainerData(3) : pot.meters; addDataSlots(meters);
        locked = addDataSlot(pot == null ? DataSlot.standalone() : new DataSlot() {
            @Override public int get() { return pot.locked() || !pot.canInteract() ? 1 : 0; }
            @Override public void set(int value) {}
        });
        fluid = addDataSlot(pot == null ? DataSlot.standalone() : new DataSlot() {
            @Override public int get() { return (int) Math.min(1000, pot.tank.amount / (FluidConstants.BUCKET / 1000)); }
            @Override public void set(int value) {}
        });
        boiling = addDataSlot(pot == null ? DataSlot.standalone() : new DataSlot() {
            @Override public int get() { return pot.isBoiling() ? 1 : 0; }
            @Override public void set(int value) {}
        });
        finished = addDataSlot(pot == null ? DataSlot.standalone() : new DataSlot() {
            @Override public int get() { return pot.hasOutput() ? 1 : 0; }
            @Override public void set(int value) {}
        });
        for (int i = 0; i < 4; i++)
        {
            final int slot = i;
            addSlot(new Slot(items, i, 8, 70 - 18 * i, Slot.Section.FUEL) {
                @Override public boolean mayPlace(ItemStack stack) { return (pot == null || !pot.reserved(slot)) && Fuel.get(stack) != null && stack.is(Firepit.FUEL); }
                @Override public int getMaxStackSize() { return 1; }
            });
        }
        int[][] positions = {{65,23},{83,23},{56,41},{74,41},{92,41}};
        for (int i = 4; i < 9; i++)
        {
            final int slot = i;
            addSlot(new Slot(items, i, positions[i - 4][0], positions[i - 4][1], Slot.Section.INPUT) {
                @Override public boolean mayPlace(ItemStack stack) { return locked.get() == 0 && (pot == null || !pot.reserved(slot)); }
                @Override public boolean mayPickup(Player player) { return locked.get() == 0 && (pot == null || !pot.reserved(slot)); }
                @Override public int getMaxStackSize() { return 1; }
            });
        }
        addStandardInventorySlots(inventory, 8, 104);
    }
    @Override public boolean stillValid(Player player)
    { return pot == null || !pot.isRemoved() && player.level().getBlockEntity(pos) == pot && player.isWithinBlockInteractionRange(pos, 4); }
    @Override public ItemStack quickMoveStack(Player player, int index)
    {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = getSlot(index); ItemStack stack = slot.getItem();
        if (stack.isEmpty() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack original = stack.copy();
        if (index < 9) { if (!moveItemStackTo(stack, 9, slots.size(), false)) return ItemStack.EMPTY; }
        else if (getSlot(0).mayPlace(stack)) { if (!moveItemStackTo(stack, 0, 4, false)) return ItemStack.EMPTY; }
        else if (!getSlot(4).mayPlace(stack) || !moveItemStackTo(stack, 4, 9, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack); return original;
    }
}
