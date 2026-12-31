/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Port of common.items.MoldItem. Both removal paths transfer the remaining heat. */
final class MoldItem extends Item
{
    MoldItem(Properties properties)
    {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        final ItemStack stack = player.getItemInHand(hand);
        final Casting.Charge mold = stack.get(Casting.METAL);
        if (mold == null || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server)
        {
            if (player.isShiftKeyDown())
            {
                final Casting.Recipe recipe = Casting.recipe(stack, mold.metal());
                if (recipe == null || recipe.amount() != mold.amount()) return InteractionResult.PASS;
                if (mold.molten(level.getGameTime(), false))
                {
                    player.sendOverlayMessage(Component.translatable("tfc.tooltip.small_vessel.alloy_molten"));
                    return InteractionResult.CONSUME;
                }
                final ItemStack result = assemble(level, mold, recipe);
                empty(server, stack, recipe);
                player.getInventory().placeItemBackInInventory(result, Prediction.SERVER_ONLY);
            }
            else if (mold.molten(level.getGameTime(), false)) CastingMenu.open(server, stack);
            else player.sendOverlayMessage(Component.translatable("tfc.tooltip.small_vessel.alloy_solid"));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack carried, Slot slot, ClickAction action, Player player, SlotAccess carriedSlot)
    {
        if (action == ClickAction.SECONDARY && !player.isCreative() && slot.allowModification(player))
        {
            final Casting.Charge mold = stack.get(Casting.METAL);
            if (mold != null && !mold.molten(player.level().getGameTime(), false))
            {
                final Casting.Recipe recipe = Casting.recipe(stack, mold.metal());
                if (recipe == null || recipe.amount() != mold.amount()) return false;
                final ItemStack result = assemble(player.level(), mold, recipe);
                final boolean noCarry = carried.isEmpty();
                final boolean stackable = ItemStack.isSameItemSameComponents(result, carried) && result.getCount() + carried.getCount() <= carried.getMaxStackSize();
                if (!noCarry && !stackable) return false;
                if (player instanceof ServerPlayer server)
                {
                    if (!carriedSlot.set(result.copyWithCount(result.getCount() + carried.getCount()))) return false;
                    empty(server, stack, recipe);
                    slot.setChanged();
                    player.containerMenu.slotsChanged(slot.container);
                }
                return true;
            }
        }
        return false;
    }

    private static ItemStack assemble(Level level, Casting.Charge mold, Casting.Recipe recipe)
    {
        final ItemStack result = new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(recipe.output())).orElseThrow());
        HeatComponent.setTemperature(result, level, mold.temperature(level.getGameTime(), false));
        return result;
    }

    private static void empty(ServerPlayer player, ItemStack mold, Casting.Recipe recipe)
    {
        mold.remove(Casting.METAL);
        if (player.getRandom().nextFloat() < recipe.chance())
        {
            mold.shrink(1);
            player.level().playSound(null, player.blockPosition(), SoundEvents.DECORATED_POT_SHATTER.value(), SoundSource.PLAYERS, 1f, 1f);
        }
    }
}
