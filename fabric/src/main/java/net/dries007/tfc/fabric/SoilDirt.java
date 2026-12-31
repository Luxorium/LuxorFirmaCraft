/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

class SoilDirt extends StoneSlide
{
    private final String variant;

    SoilDirt(Properties properties, String variant)
    {
        super(properties);
        this.variant = variant;
    }

    static InteractionResult transform(ItemStack stack, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit, String variant)
    {
        if (hit.getDirection() == Direction.DOWN || !level.getBlockState(pos.above()).isAir()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        final boolean till = stack.is(ItemTags.HOES) || stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, LFC.id("tools/hoe"))) || stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "tools/hoe")));
        final boolean flatten = stack.is(ItemTags.SHOVELS) || stack.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "tools/shovel")));
        if (!till && !flatten) return InteractionResult.TRY_WITH_EMPTY_HAND;
        final Block target = BuiltInRegistries.BLOCK.getOptional(LFC.id((till ? "farmland/" : "grass_path/") + variant)).orElse(null);
        if (target == null) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (!level.isClientSide())
        {
            if (!level.setBlockAndUpdate(pos, target.defaultBlockState())) return InteractionResult.FAIL;
            level.playSound(null, pos, till ? SoundEvents.HOE_TILL : SoundEvents.SHOVEL_FLATTEN, SoundSource.BLOCKS, 1f, 1f);
            stack.hurtAndBreak(1, player, hand);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        return transform(stack, level, pos, player, hand, hit, variant);
    }
}
