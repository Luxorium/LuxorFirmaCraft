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
    public void inventoryTick(ItemStack stack, net.minecraft.server.level.ServerLevel level,
        net.minecraft.world.entity.Entity owner, net.minecraft.world.entity.EquipmentSlot slot)
    {
        if (hasLegacyFluid(stack)) migrate(stack, level);
    }

    static boolean hasLegacyFluid(ItemStack stack)
    {
        final var type = BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(LFC.id("fluid")).orElse(null);
        return type != null && stack.has(type);
    }

    /** Preserve unknown legacy fluids until they can be represented without losing data. */
    @SuppressWarnings("unchecked")
    static boolean migrate(ItemStack stack, Level level)
    {
        final var type = (net.minecraft.core.component.DataComponentType<net.minecraft.nbt.CompoundTag>)
            (net.minecraft.core.component.DataComponentType<?>) BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(LFC.id("fluid")).orElse(null);
        if (type == null) return false;
        final var raw = stack.get(type);
        if (raw == null) return true;
        if (!(level instanceof net.minecraft.server.level.ServerLevel server) || stack.has(Casting.METAL)) return false;
        if (raw.isEmpty()) { stack.remove(type); return true; }
        if (!raw.keySet().stream().allMatch(key -> key.equals("id") || key.equals("amount") || key.equals("components"))) return false;
        if (raw.contains("components") && raw.getCompound("components").filter(net.minecraft.nbt.CompoundTag::isEmpty).isEmpty()) return false;
        final var id = Identifier.tryParse(raw.getStringOr("id", ""));
        final int amount = raw.getIntOr("amount", 0);
        if (id == null || amount <= 0) return false;
        final String metal = MetalAlloy.fluidKey(id);
        if (!Metals.exists(metal)) return false;
        final MetalAlloy alloy = new MetalAlloy();
        // Saved molds can exceed current config limits; preserve those contents intact.
        if (alloy.fill(metal, amount, Integer.MAX_VALUE) != amount) return false;
        final HeatComponent heat = stack.get(HeatComponent.TYPE);
        final float temperature = heat == null ? 0 : heat.temperature(stack, CalendarSystem.playerTicks(server));
        stack.set(Casting.METAL, new Casting.Charge(alloy, temperature, level.getGameTime()));
        stack.remove(type);
        return true;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        final ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer && !migrate(stack, level)) return InteractionResult.CONSUME;
        final Casting.Charge mold = stack.get(Casting.METAL);
        if (mold == null || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server)
        {
            if (player.isShiftKeyDown())
            {
                final Casting.Recipe recipe = Casting.recipe(player.level(), stack, mold.metal(player.level()));
                if (recipe == null || recipe.amount() != mold.amount()) return InteractionResult.PASS;
                if (mold.molten(level, level.getGameTime(), false))
                {
                    player.sendOverlayMessage(Component.translatable("tfc.tooltip.small_vessel.alloy_molten"));
                    return InteractionResult.CONSUME;
                }
                final ItemStack result = assemble(level, mold, recipe);
                empty(server, stack, recipe);
                player.getInventory().placeItemBackInInventory(result, Prediction.SERVER_ONLY);
            }
            else if (mold.molten(level, level.getGameTime(), false)) CastingMenu.open(server, stack);
            else player.sendOverlayMessage(Component.translatable("tfc.tooltip.small_vessel.alloy_solid"));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack carried, Slot slot, ClickAction action, Player player, SlotAccess carriedSlot)
    {
        if (player instanceof ServerPlayer && !migrate(stack, player.level())) return false;
        if (action == ClickAction.SECONDARY && !player.isCreative() && slot.allowModification(player))
        {
            final Casting.Charge mold = stack.get(Casting.METAL);
            if (mold != null && !mold.molten(player.level(), player.level().getGameTime(), false))
            {
                final Casting.Recipe recipe = Casting.recipe(player.level(), stack, mold.metal(player.level()));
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
        final ItemStack result = recipe.stack() != null ? recipe.stack().copy()
            : new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(recipe.output())).orElseThrow());
        HeatComponent.setTemperature(result, level, mold.temperature(level, level.getGameTime(), false));
        return result;
    }

    private static void empty(ServerPlayer player, ItemStack mold, Casting.Recipe recipe)
    {
        final Casting.Charge charge = mold.get(Casting.METAL);
        if (charge != null) Casting.storePotteryHeat(mold, player.level(), charge.temperature(player.level(), player.level().getGameTime(), false));
        mold.remove(Casting.METAL);
        if (player.getRandom().nextFloat() < recipe.chance())
        {
            mold.shrink(1);
            player.level().playSound(null, player.blockPosition(), SoundEvents.DECORATED_POT_SHATTER.value(), SoundSource.PLAYERS, 1f, 1f);
        }
    }
}
