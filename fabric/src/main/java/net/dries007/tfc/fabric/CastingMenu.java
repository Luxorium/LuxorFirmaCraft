/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class CastingMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<CastingMenu, ItemStack> TYPE = new ExtendedMenuType<>(CastingMenu::new, ItemStack.STREAM_CODEC);

    static void register()
    {
        Registry.register(BuiltInRegistries.MENU, LFC.id("vessel"), TYPE);
    }

    static void open(ServerPlayer player, ItemStack stack)
    {
        player.openMenu(new ExtendedMenuProvider<ItemStack>()
        {
            @Override
            public ItemStack getScreenOpeningData(ServerPlayer viewer)
            {
                return stack.copy();
            }

            @Override
            public Component getDisplayName()
            {
                return stack.getHoverName();
            }

            @Override
            public CastingMenu createMenu(int id, Inventory inventory, Player viewer)
            {
                return new CastingMenu(id, inventory, stack);
            }
        });
    }

    final boolean pouring;
    final SimpleContainer contents;
    private final Player owner;
    private final ItemStack source;
    private final int selected;
    private final int locked;
    private long lastPour = Long.MIN_VALUE;

    private CastingMenu(int id, Inventory inventory, ItemStack stack)
    {
        super(TYPE, id);
        owner = inventory.player;
        source = stack;
        selected = inventory.getSelectedSlot();
        pouring = stack.has(Casting.METAL);
        final int size = pouring ? 1 : Casting.SLOTS;
        locked = size + 27 + selected;
        contents = new SimpleContainer(size)
        {
            @Override
            public void setChanged()
            {
                super.setChanged();
                if (!pouring && owner instanceof ServerPlayer && CastingMenu.this.stillValid(owner))
                {
                    VesselItem.write(source, owner, getItems());
                }
            }
        };
        if (!pouring) VesselItem.read(stack, owner, contents.getItems());
        for (int i = 0; i < size; i++)
        {
            final int x = pouring ? 80 : 71 + i % 2 * 18;
            final int y = pouring ? 34 : 23 + i / 2 * 18;
            addSlot(new Slot(contents, i, x, y, Slot.Section.INPUT)
            {
                @Override
                public boolean mayPlace(ItemStack input)
                {
                    if (!pouring) return VesselItem.canContainItem(input);
                    final Casting.Charge metal = held().get(Casting.METAL);
                    return metal != null && Casting.capacity(input, metal.metal()) > 0;
                }

                @Override
                public int getMaxStackSize()
                {
                    return pouring ? 1 : Casting.SLOT_LIMIT;
                }
            });
        }
        addStandardInventorySlots(inventory, 8, 84);
    }

    ItemStack held()
    {
        return getSlot(locked).getItem();
    }

    @Override
    public boolean stillValid(Player player)
    {
        return player == owner && !player.isSpectator() && player.isAlive()
            && selected == player.getInventory().getSelectedSlot()
            && (!(player instanceof ServerPlayer) || player.getMainHandItem() == source && source.getCount() == 1);
    }

    @Override
    public void broadcastChanges()
    {
        if (pouring && owner instanceof ServerPlayer && stillValid(owner) && !contents.isEmpty())
        {
            // Menu clicks can call broadcastChanges several times during one tick.
            final long now = owner.level().getGameTime();
            if (now != lastPour)
            {
                lastPour = now;
                Casting.pour(source, contents.getItem(0), now);
            }
        }
        super.broadcastChanges();
    }

    @Override
    public void clicked(int slot, int button, ContainerInput input, Player player)
    {
        if (!stillValid(player) || slot == locked || input == ContainerInput.SWAP || input == ContainerInput.PICKUP_ALL) return;
        super.clicked(slot, button, input, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index)
    {
        if (!stillValid(player) || index < 0 || index >= slots.size() || index == locked) return ItemStack.EMPTY;
        final Slot slot = getSlot(index);
        final ItemStack stack = slot.getItem();
        final ItemStack copy = stack.copy();
        final int size = contents.getContainerSize();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        if (index < size)
        {
            if (!moveItemStackTo(stack, size, slots.size(), true)) return ItemStack.EMPTY;
        }
        else if (!getSlot(0).mayPlace(stack) || !moveItemStackTo(stack, 0, size, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return copy;
    }

    @Override
    public void removed(Player player)
    {
        super.removed(player);
        if (pouring && player instanceof ServerPlayer) clearContainer(player, contents);
    }
}
