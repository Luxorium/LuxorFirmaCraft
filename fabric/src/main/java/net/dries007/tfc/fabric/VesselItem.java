/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;

import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;
import net.dries007.tfc.fabric.common.component.size.Size;

/** Port of common.items.VesselItem using the vanilla item container component. */
final class VesselItem extends Item
{
    VesselItem(Properties properties)
    {
        super(properties);
    }

    static boolean canContainItem(ItemStack stack)
    {
        return !stack.isEmpty() && stack.getItem().canFitInsideContainerItems()
            && !stack.has(Casting.METAL) && !stack.has(DataComponents.CONTAINER)
            && !stack.has(DataComponents.BUNDLE_CONTENTS) && !stack.has(DataComponents.BLOCK_ENTITY_DATA)
            && ItemSizeManager.get(stack).getSize(stack).isEqualOrSmallerThan(Size.SMALL);
    }

    static void read(ItemStack stack, Player player, NonNullList<ItemStack> items)
    {
        stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(items);
        if (player.level() instanceof ServerLevel level)
        {
            for (ItemStack input : items)
                if (!input.isEmpty()) Survival.setPreserved(level, input, false);
        }
    }

    static void write(ItemStack stack, Player player, List<ItemStack> items)
    {
        if (items.stream().allMatch(ItemStack::isEmpty))
        {
            stack.remove(DataComponents.CONTAINER);
            return;
        }
        // Keep the live menu stacks unsealed, including on vanilla's slotless removal path.
        final NonNullList<ItemStack> stored = NonNullList.withSize(Casting.SLOTS, ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++)
        {
            final ItemStack input = items.get(i);
            if (input.isEmpty()) continue;
            final ItemStack copy = input.copy();
            if (player.level() instanceof ServerLevel level) Survival.setPreserved(level, copy, true);
            stored.set(i, copy);
        }
        stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(stored));
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack stack, Slot slot, ClickAction action, Player player)
    {
        if (!stack.has(Casting.METAL) && !player.isCreative() && action == ClickAction.SECONDARY)
        {
            final NonNullList<ItemStack> contents = NonNullList.withSize(Casting.SLOTS, ItemStack.EMPTY);
            read(stack, player, contents);
            for (int i = Casting.SLOTS - 1; i >= 0; i--)
            {
                final ItemStack extracted = contents.get(i);
                if (!extracted.isEmpty())
                {
                    final int count = extracted.getCount();
                    final ItemStack leftover = slot.safeInsert(extracted);
                    if (leftover.getCount() != count)
                    {
                        contents.set(i, leftover);
                        write(stack, player, contents);
                        player.containerMenu.slotsChanged(slot.container);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack carried, Slot slot, ClickAction action, Player player, SlotAccess carriedSlot)
    {
        if (!stack.has(Casting.METAL) && !player.isCreative() && action == ClickAction.SECONDARY && slot.allowModification(player))
        {
            final NonNullList<ItemStack> contents = NonNullList.withSize(Casting.SLOTS, ItemStack.EMPTY);
            read(stack, player, contents);
            if (!carried.isEmpty())
            {
                if (!canContainItem(carried)) return false;
                final int count = carried.getCount();
                final ItemStack remaining = carried.copy();
                final int slotCapacity = Math.min(remaining.getMaxStackSize(), Casting.SLOT_LIMIT);
                for (int i = 0; i < Casting.SLOTS && !remaining.isEmpty(); i++)
                {
                    // Same insert rule as common.component.item.ItemComponent.
                    final ItemStack current = contents.get(i);
                    if (!current.isEmpty() && !ItemStack.isSameItemSameComponents(current, remaining)) continue;
                    final int inserted = Math.min(slotCapacity - current.getCount(), remaining.getCount());
                    if (inserted <= 0) continue;
                    contents.set(i, remaining.copyWithCount(current.getCount() + inserted));
                    remaining.shrink(inserted);
                }
                if (remaining.getCount() == count || !carriedSlot.set(remaining)) return false;
            }
            else
            {
                int i = Casting.SLOTS - 1;
                while (i >= 0 && contents.get(i).isEmpty()) i--;
                if (i < 0 || !carriedSlot.set(contents.get(i))) return false;
                contents.set(i, ItemStack.EMPTY);
            }
            write(stack, player, contents);
            slot.setChanged();
            player.containerMenu.slotsChanged(slot.container);
            return true;
        }
        return false;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!player.isShiftKeyDown() && player instanceof ServerPlayer server)
        {
            final ItemStack stack = player.getItemInHand(hand);
            final Casting.Charge alloy = stack.get(Casting.METAL);
            if (alloy == null || alloy.molten(level.getGameTime(), true)) CastingMenu.open(server, stack);
            else player.sendOverlayMessage(Component.translatable("tfc.tooltip.small_vessel.alloy_solid"));
        }
        return InteractionResult.SUCCESS;
    }
}
