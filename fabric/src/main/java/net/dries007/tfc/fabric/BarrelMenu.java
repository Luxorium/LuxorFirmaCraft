/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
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
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class BarrelMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<BarrelMenu, BlockPos> TYPE = new ExtendedMenuType<>(BarrelMenu::new, BlockPos.STREAM_CODEC);
    final BlockPos pos;
    private final BarrelData barrel;
    private final ServerPlayer viewer;
    private long resendAt = Long.MIN_VALUE;
    private long visualRevision = -1;
    private long lastVisualTick = Long.MIN_VALUE;
    final ContainerData meters;

    static void register() { Registry.register(BuiltInRegistries.MENU, LFC.id("barrel"), TYPE); }
    static void open(ServerPlayer player, BarrelData barrel)
    {
        player.openMenu(new ExtendedMenuProvider<BlockPos>() {
            @Override public BlockPos getScreenOpeningData(ServerPlayer viewer) { return barrel.getBlockPos(); }
            @Override public Component getDisplayName() { return barrel.getDisplayName(); }
            @Override public BarrelMenu createMenu(int id, Inventory inventory, Player viewer) { return create(id, inventory, barrel); }
        });
    }
    static BarrelMenu create(int id, Inventory inventory, BarrelData data) { return new BarrelMenu(id, inventory, data.getBlockPos(), data); }
    private BarrelMenu(int id, Inventory inventory, BlockPos pos) { this(id, inventory, pos, null); }
    private BarrelMenu(int id, Inventory inventory, BlockPos pos, BarrelData barrel)
    {
        super(TYPE, id);
        this.pos = pos; this.barrel = barrel; this.viewer = inventory.player instanceof ServerPlayer serverPlayer ? serverPlayer : null;
        final SimpleContainer items = barrel == null ? new SimpleContainer(9) : barrel.inventory;
        meters = barrel == null ? new SimpleContainerData(3) : new ContainerData() {
            @Override public int get(int index)
            {
                return switch (index) {
                    case 0 -> (int) (barrel.tank.amount / BarrelData.PER_MB) & 0xffff;
                    case 2 -> (int) (barrel.tank.amount / BarrelData.PER_MB) >>> 16;
                    case 1 -> barrel.sealed() ? 1 : 0;
                    default -> 0;
                };
            }
            @Override public void set(int index, int value) {}
            @Override public int getCount() { return 3; }
        };
        addDataSlots(meters);
        addSlot(slot(items, 0, 35, 20, Slot.Section.INPUT));
        addSlot(slot(items, 1, 35, 54, Slot.Section.RESULT));
        addSlot(slot(items, 2, 89, 37, Slot.Section.INPUT));
        addStandardInventorySlots(inventory, 8, 96);
    }

    private Slot slot(SimpleContainer items, int index, int x, int y, Slot.Section section)
    {
        return new Slot(items, index, x, y, section) {
            @Override public boolean mayPlace(ItemStack stack)
            { return !sealed() && index != 1 && BarrelData.validItem(index, stack) && (barrel == null || barrel.canInteract()); }
            @Override public boolean mayPickup(Player player) { return !sealed() && (barrel == null || barrel.canInteract()); }
        };
    }
    // ContainerSetData transmits signed shorts.
    int amount() { return (meters.get(0) & 0xffff) | (meters.get(2) << 16); }
    boolean sealed() { return meters.get(1) != 0; }
    @Override public void broadcastChanges()
    {
        super.broadcastChanges();
        if (viewer == null || viewer.containerMenu != this || barrel == null || !stillValid(viewer)) return;
        final long tick = viewer.level().getGameTime();
        if (resendAt == Long.MIN_VALUE) resendAt = tick + 2;
        if (visualRevision != barrel.clientRevision() || tick >= resendAt || tick - lastVisualTick >= 20 || lastVisualTick == Long.MIN_VALUE)
        {
            viewer.connection.send(net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(barrel,
                (entity, registries) -> barrel.menuView(registries)));
            visualRevision = barrel.clientRevision();
            lastVisualTick = tick;
            if (tick >= resendAt) resendAt = Long.MAX_VALUE;
        }
    }
    @Override public boolean stillValid(Player player)
    {
        return barrel == null || barrel.canInteract() && InputValidation.blockEntity(player, barrel);
    }
    @Override public boolean clickMenuButton(Player player, int button)
    {
        if (button != 0 || barrel == null || !player.canInteractWithLevel() || !stillValid(player) || player.level().isClientSide()) return false;
        Barrel.toggle(player.level(), pos, barrel.getBlockState(), barrel);
        return true;
    }
    @Override public void clicked(int index, int button, ContainerInput input, Player player)
    {
        if (sealed() && index >= 0 && index < 3) return;
        super.clicked(index, button, input, player);
    }
    @Override public ItemStack quickMoveStack(Player player, int index)
    {
        if (sealed() || !stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        final Slot slot = getSlot(index);
        final ItemStack stack = slot.getItem();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        final ItemStack original = stack.copy();
        if (index < 3)
        {
            if (!moveItemStackTo(stack, 3, slots.size(), false)) return ItemStack.EMPTY;
        }
        else if (getSlot(0).mayPlace(stack))
        {
            if (!moveItemStackTo(stack, 0, 1, false)) return ItemStack.EMPTY;
        }
        else if (!getSlot(2).mayPlace(stack) || !moveItemStackTo(stack, 2, 3, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
