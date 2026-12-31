/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

final class PotteryJug extends Item
{
    private static final String WATER = "tfc:jug_water";
    private static final int CAPACITY = 100;
    private static final Component WATER_NAME = Component.translatable("block.minecraft.water");
    private static final ItemLore WATER_LORE = new ItemLore(List.of(
        Component.translatable("tfc.tooltip.fluid_units_and_capacity_of", CAPACITY, CAPACITY, WATER_NAME)));

    PotteryJug(Properties properties)
    {
        super(properties);
    }

    private static boolean filled(ItemStack stack)
    {
        final CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getIntOr(WATER, 0) == CAPACITY;
    }

    private static void setFilled(ItemStack stack, boolean filled)
    {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            if (filled) tag.putInt(WATER, CAPACITY);
            else tag.remove(WATER);
        });
        stack.set(DataComponents.ITEM_MODEL, LFC.id(filled ? "ceramic/jug_filled" : "ceramic/jug"));
        final ItemLore lore = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
        if (filled && lore.lines().isEmpty()) stack.set(DataComponents.LORE, WATER_LORE);
        else if (!filled && lore.equals(WATER_LORE)) stack.set(DataComponents.LORE, ItemLore.EMPTY);
    }

    @Override
    public Component getName(ItemStack stack)
    {
        return filled(stack) ? Component.translatable("item.tfc.ceramic.jug.filled", WATER_NAME) : super.getName(stack);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        final ItemStack stack = player.getItemInHand(hand);
        if (!filled(stack))
        {
            final BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
            if (hit.getType() == HitResult.Type.BLOCK && level.getFluidState(hit.getBlockPos()).isSourceOfType(Fluids.WATER))
            {
                if (!level.mayInteract(player, hit.getBlockPos())) return InteractionResult.FAIL;
                if (!level.isClientSide())
                {
                    setFilled(stack, true);
                    level.playSound(null, hit.getBlockPos(), SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, 1f, 1f);
                }
            }
            else if (!level.isClientSide())
            {
                level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_FLUTE, SoundSource.PLAYERS, 0.6f, 0.8f + (float) player.getLookAngle().y() / 2f);
            }
            return InteractionResult.SUCCESS;
        }

        if (player.isShiftKeyDown())
        {
            if (!level.isClientSide())
            {
                setFilled(stack, false);
                level.playSound(null, player.blockPosition(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.5f, 1.2f);
            }
            return InteractionResult.CONSUME;
        }
        if (Survival.thirst(player) >= 100f) return InteractionResult.FAIL;
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack)
    {
        return ItemUseAnimation.DRINK;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity)
    {
        return 32;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity)
    {
        if (entity instanceof ServerPlayer player && filled(stack))
        {
            setFilled(stack, false);
            Survival.drinkWater(player, CAPACITY);
            level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 1f, 1f);
            if (player.getRandom().nextFloat() < 0.02f)
            {
                stack.shrink(1);
                level.playSound(null, player.blockPosition(), SoundEvents.DECORATED_POT_SHATTER, SoundSource.PLAYERS, 1f, 1f);
            }
        }
        return stack;
    }
}
