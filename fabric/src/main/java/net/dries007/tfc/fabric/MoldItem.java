/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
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
public final class MoldItem extends Item
{
    private static final String EMPTY_LIMIT = "tfc:mold_previous_max_stack";

    /** Both vanilla slots and Fabric transfer variants consult the component, including after a save or a network copy. */
    public static void updateLimit(ItemStack stack, DataComponentType<?> changed)
    {
        final var legacy = BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(LFC.id("fluid")).orElse(null);
        if (changed != null && changed != Casting.METAL && changed != legacy) return;
        final boolean filled = stack.has(Casting.METAL) || legacy != null && stack.get(legacy) instanceof CompoundTag tag && !tag.isEmpty();
        final CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        final boolean recorded = custom != null && custom.copyTag().contains(EMPTY_LIMIT);
        if (filled)
        {
            final int current = stack.getMaxStackSize();
            if (!recorded) CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(EMPTY_LIMIT, current));
            if (current != 1) stack.set(DataComponents.MAX_STACK_SIZE, 1);
        }
        else if (recorded)
        {
            final int previous = custom.copyTag().getIntOr(EMPTY_LIMIT, stack.getItem().getDefaultMaxStackSize());
            stack.set(DataComponents.MAX_STACK_SIZE, Math.clamp(previous, 1, 99));
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(EMPTY_LIMIT));
        }
    }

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
        stack.set(Casting.METAL, Casting.Charge.at(level, alloy, temperature, level.getGameTime()));
        stack.remove(type);
        return true;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        final ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer && !migrate(stack, level)) return InteractionResult.CONSUME;
        final Casting.Charge mold = stack.get(Casting.METAL);
        if (mold == null || stack.getCount() != 1 || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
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
                final ItemStack result = assemble(level, stack, mold, recipe);
                // Give the casting before a broken mold frees the hand slot that use() will clear.
                player.getInventory().placeItemBackInInventory(result, Prediction.SERVER_ONLY);
                empty(server, stack, recipe);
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
        if (stack.getCount() == 1 && action == ClickAction.SECONDARY && !player.isCreative() && slot.allowModification(player))
        {
            final Casting.Charge mold = stack.get(Casting.METAL);
            if (mold != null && !mold.molten(player.level(), player.level().getGameTime(), false))
            {
                final Casting.Recipe recipe = Casting.recipe(player.level(), stack, mold.metal(player.level()));
                if (recipe == null || recipe.amount() != mold.amount()) return false;
                final ItemStack result = assemble(player.level(), stack, mold, recipe);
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

    private static ItemStack assemble(Level level, ItemStack input, Casting.Charge mold, Casting.Recipe recipe)
    {
        final ItemStack result = recipe.assemble(input, level);
        Casting.heatResult(result, level, mold.temperature(level, level.getGameTime(), false));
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
            player.level().playSound(null, player.blockPosition(), JugSounds.CERAMIC_BREAK, SoundSource.PLAYERS, 1f, 1f);
        }
    }
}
