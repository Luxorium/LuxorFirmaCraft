/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import net.dries007.tfc.fabric.util.data.Fuel;

import static net.dries007.tfc.fabric.FirepitData.*;

final class FirepitMenu extends AbstractContainerMenu
{
    private static final ExtendedMenuType<FirepitMenu, BlockPos> TYPE = new ExtendedMenuType<>(FirepitMenu::new, BlockPos.STREAM_CODEC);
    private final BlockPos pos;
    private final FirepitData pit;
    final SimpleContainerData meters;

    static void register()
    {
        Registry.register(BuiltInRegistries.MENU, LFC.id("firepit"), TYPE);
    }

    static void open(ServerPlayer player, FirepitData pit)
    {
        player.openMenu(new ExtendedMenuProvider<BlockPos>()
        {
            @Override public BlockPos getScreenOpeningData(ServerPlayer viewer) { return pit.getBlockPos(); }
            @Override public Component getDisplayName() { return pit.displayName(); }
            @Override public FirepitMenu createMenu(int id, Inventory inventory, Player viewer)
            {
                return new FirepitMenu(id, inventory, pit.getBlockPos(), pit);
            }
        });
    }

    private FirepitMenu(int id, Inventory inventory, BlockPos pos)
    {
        this(id, inventory, pos, null);
    }

    private FirepitMenu(int id, Inventory inventory, BlockPos pos, FirepitData pit)
    {
        super(TYPE, id);
        this.pos = pos;
        this.pit = pit;
        final SimpleContainer items = pit == null ? new SimpleContainer(SIZE) : pit.inventory;
        meters = pit == null ? new SimpleContainerData(3) : pit.meters;
        addDataSlots(meters);
        for (int i = 0; i < INPUT; ++i)
        {
            final int slot = i;
            addSlot(new Slot(items, i, 8, 70 - 18 * i, Slot.Section.FUEL)
            {
                @Override public boolean mayPlace(ItemStack stack) { return slot == 3 && (pit == null || !pit.reserved(slot)) && Fuel.get(stack) != null && stack.is(Firepit.FUEL); }
                @Override public int getMaxStackSize() { return 1; }
            });
        }
        addSlot(new Slot(items, INPUT, 80, 29, Slot.Section.INPUT)
        {
            @Override public boolean mayPlace(ItemStack stack)
            {
                if (pit != null && pit.reserved(INPUT)) return false;
                return Metals.heat(stack) != null || (inventory.player.level() instanceof ServerLevel server && server.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE,
                    new FirepitHeatingRecipe.Input(stack), server).isPresent()) || inventory.player.level().isClientSide() || Casting.canFire(stack) || Pottery.firing(stack) != null
                    || Metals.melt(stack) != null || Float.isFinite(Survival.cookingTemperature(stack));
            }
            @Override public int getMaxStackSize() { return 1; }
        });
        for (int i = FIRST_OUTPUT; i < SIZE; ++i)
        {
            final int slot = i;
            addSlot(new Slot(items, i, 71 + (i - FIRST_OUTPUT) * 18, 57, Slot.Section.RESULT)
            {
                @Override public boolean mayPlace(ItemStack stack) { return pit == null || !pit.reserved(slot); }
                @Override public int getMaxStackSize(ItemStack stack)
                {
                    return Casting.isVessel(stack) || stack.getItem() instanceof MoldItem ? 1 : super.getMaxStackSize(stack);
                }
            });
        }
        addStandardInventorySlots(inventory, 8, 104);
    }

    @Override
    public boolean stillValid(Player player)
    {
        return pit == null || !pit.isRemoved() && player.level().getBlockEntity(pos) == pit && player.isWithinBlockInteractionRange(pos, 4);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index)
    {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        final Slot slot = getSlot(index);
        final ItemStack stack = slot.getItem();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        final ItemStack copy = stack.copy();
        if (index < SIZE)
        {
            if (!moveItemStackTo(stack, SIZE, slots.size(), true)) return ItemStack.EMPTY;
        }
        else if (getSlot(3).mayPlace(stack))
        {
            if (!moveItemStackTo(stack, 3, INPUT, false)) return ItemStack.EMPTY;
        }
        else if ((Casting.isVessel(stack) || stack.getItem() instanceof MoldItem) && !Casting.canFire(stack))
        {
            if (!moveItemStackTo(stack, FIRST_OUTPUT, SIZE, false)) return ItemStack.EMPTY;
        }
        else if (!getSlot(INPUT).mayPlace(stack) || !moveItemStackTo(stack, INPUT, FIRST_OUTPUT, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return copy;
    }
}
