/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Upstream 128-use flint and pyrite, including weak and strong ignition. */
final class FlintAndPyrite extends Item
{
    FlintAndPyrite(Properties properties) { super(properties.durability(128)); }
    @Override public InteractionResult useOn(UseOnContext context)
    {
        Player player=context.getPlayer(); if(player==null) return InteractionResult.CONSUME;
        var level=context.getLevel(); ItemStack stack=context.getItemInHand();
        BlockHitResult hit=getPlayerPOVHitResult(level,player,ClipContext.Fluid.NONE);
        if(hit.getType()!=HitResult.Type.BLOCK) return InteractionResult.CONSUME;
        var pos=hit.getBlockPos(); var adjacent=pos.relative(hit.getDirection());
        if(!level.mayInteract(player,pos) || !level.mayInteract(player,adjacent) || !player.mayUseItemAt(adjacent,hit.getDirection(),stack)) return InteractionResult.FAIL;
        if(!player.isCreative()) stack.hurtAndBreak(1,player,context.getHand());
        level.playSound(player,pos,SoundEvents.FLINTANDSTEEL_USE,SoundSource.BLOCKS,1f,level.getRandom().nextFloat()*.4f+.8f);
        if(level instanceof ServerLevel server)
        {
            float chance=(float)FiremakingConfig.flintAndPyriteChance();
            boolean strong=level.getRandom().nextFloat()<chance;
            float creationChance=level.isRainingAt(pos.above()) ? .3f : chance;
            FiremakingTargets.attempt(server, pos, hit.getDirection(), player, stack, strong, creationChance);
        }
        return InteractionResult.CONSUME;
    }
}
