/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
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

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, net.minecraft.world.entity.Entity owner,
        net.minecraft.world.entity.EquipmentSlot slot)
    {
        if (stack.has(PotteryLegacyComponents.VESSEL)) migrate(stack, level);
    }

    /** Convert only after the entire legacy composition is representable, retaining the original on failure. */
    static boolean migrate(ItemStack stack, Level level)
    {
        final net.minecraft.nbt.CompoundTag encoded = stack.get(PotteryLegacyComponents.VESSEL);
        if (encoded == null) return true;
        if (!(level instanceof ServerLevel server)) return false;
        final PotteryLegacyComponents.Vessel legacy = PotteryLegacyComponents.Vessel.CODEC
            .parse(net.minecraft.resources.RegistryOps.create(net.minecraft.nbt.NbtOps.INSTANCE, server.registryAccess()), encoded).result().orElse(null);
        if (legacy == null) return false;
        if (stack.has(DataComponents.CONTAINER) || stack.has(Casting.METAL)) return false;
        final Map<String, Double> components = new HashMap<>();
        for (var entry : legacy.fluid().content().entrySet())
        {
            final var id = net.minecraft.resources.Identifier.tryParse(entry.getKey());
            if (id == null) return false;
            final String metal = MetalAlloy.fluidKey(id);
            if (!Metals.exists(metal)) return false;
            components.merge(metal, entry.getValue(), Double::sum);
        }
        final MetalAlloy alloy;
        try { alloy = new MetalAlloy(legacy.fluid().amount(), components); }
        catch (IllegalArgumentException invalid) { return false; }
        // Older worlds may have used a larger configured capacity. Keep the
        // excess so it can be drained; current capacity only limits new fills.
        if (legacy.items().size() != Casting.SLOTS) return false;
        final ItemContainerContents contents = ItemContainerContents.fromItems(legacy.items());
        final HeatComponent oldHeat = stack.get(HeatComponent.TYPE);
        final float temperature = oldHeat == null ? 0 : oldHeat.temperature(stack, CalendarSystem.playerTicks(server));
        if (!contents.equals(ItemContainerContents.EMPTY)) stack.set(DataComponents.CONTAINER, contents);
        if (alloy.amount() > 0) stack.set(Casting.METAL, Casting.Charge.at(level, alloy, temperature, level.getGameTime(), Casting.solidCapacity(stack)));
        stack.remove(PotteryLegacyComponents.VESSEL);
        return true;
    }

    /** Never truncate components written by a newer or unsupported container implementation. */
    static boolean validContents(ItemStack stack)
    { return stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).size() <= Casting.SLOTS; }

    private static boolean inventoryMode(ItemStack stack, Player player)
    {
        if (!migrate(stack, player.level()) || !validContents(stack) || stack.has(Casting.METAL)) return false;
        final HeatComponent heat = stack.get(HeatComponent.TYPE);
        if (heat == null) return true;
        final long now = player.level() instanceof ServerLevel server ? CalendarSystem.playerTicks(server) : player.level().getGameTime();
        return heat.temperature(stack, now) <= 0;
    }

    static boolean canContainItem(ItemStack stack)
    {
        return canContainItem(stack, TFCConfig.SERVER.smallVesselMaximumItemSize.get());
    }

    static boolean canContainItem(ItemStack stack, Size limit)
    {
        return !stack.isEmpty() && ItemSizeManager.get(stack).getSize(stack).isEqualOrSmallerThan(limit);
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
        if (TFCConfig.server(player.level()).enableSmallVesselInventoryInteraction.get() && inventoryMode(stack, player) && !player.isCreative() && action == ClickAction.SECONDARY)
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
        if (TFCConfig.server(player.level()).enableSmallVesselInventoryInteraction.get() && inventoryMode(stack, player) && !player.isCreative() && action == ClickAction.SECONDARY && slot.allowModification(player))
        {
            final NonNullList<ItemStack> contents = NonNullList.withSize(Casting.SLOTS, ItemStack.EMPTY);
            read(stack, player, contents);
            if (!carried.isEmpty())
            {
                if (!canContainItem(carried, TFCConfig.server(player.level()).smallVesselMaximumItemSize.get())) return false;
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
    public java.util.Optional<net.minecraft.world.inventory.tooltip.TooltipComponent> getTooltipImage(ItemStack stack)
    { return VesselTooltip.forSmall(stack); }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!player.isShiftKeyDown() && player instanceof ServerPlayer server)
        {
            final ItemStack stack = player.getItemInHand(hand);
            if (!migrate(stack, level) || !validContents(stack))
            {
                player.sendOverlayMessage(Component.translatable("tfc.fabric.recovery", stack.getHoverName()));
                return InteractionResult.CONSUME;
            }
            final Casting.Charge alloy = stack.get(Casting.METAL);
            if (alloy == null && !inventoryMode(stack, player)) player.sendOverlayMessage(Component.translatable("tfc.tooltip.small_vessel.inventory_too_hot"));
            else if (alloy == null || alloy.molten(level, level.getGameTime(), true)) CastingMenu.open(server, stack);
            else player.sendOverlayMessage(Component.translatable("tfc.tooltip.small_vessel.alloy_solid"));
        }
        return InteractionResult.SUCCESS;
    }
}
