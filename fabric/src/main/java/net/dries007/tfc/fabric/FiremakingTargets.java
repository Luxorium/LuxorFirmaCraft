/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** The supported upstream StartFireEvent targets, including weak ignition. */
final class FiremakingTargets
{
    static boolean special(ServerLevel level,BlockPos pos,Player player)
    {
        BlockState state=level.getBlockState(pos);
        if(Candles.light(level,pos,player)) return true;
        if(state.getBlock() instanceof FireJackLantern || state.is(net.minecraft.world.level.block.Blocks.CARVED_PUMPKIN))
            return FireJackLantern.light(level,pos);
        if(state.getBlock() instanceof MetalLamp && state.hasProperty(BlockStateProperties.LIT) && !state.getValue(BlockStateProperties.LIT))
        { MetalLamp.light(level,pos); return true; }
        if(state.getBlock() instanceof TntBlock && TntBlock.prime(level,pos,player,ItemStack.EMPTY))
        { level.removeBlock(pos,false); return true; }
        if(state.getBlock() instanceof GlassBowl && level.getBlockEntity(pos) instanceof GlassBowl.Data bowl
            && bowl.unresolved==null && bowl.items.getFirst().is(Items.GUNPOWDER))
        {
            int count=bowl.items.getFirst().getCount(); bowl.items.set(0,ItemStack.EMPTY); bowl.setChanged();
            level.explode(null,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,count/6f+2f,Level.ExplosionInteraction.BLOCK);
            return true;
        }
        return false;
    }
    static boolean start(ServerLevel level,BlockPos pos,Direction face,Player player,boolean strong,float chance)
    {
        return attempt(level, pos, face, player, player == null ? ItemStack.EMPTY : player.getMainHandItem(), strong, chance) == TFCEvents.Action.HANDLED;
    }

    static TFCEvents.Action attempt(ServerLevel level, BlockPos pos, Direction face, Player player, ItemStack tool, boolean strong, float chance)
    {
        final BlockPos adjacent = pos.relative(face);
        if (!level.getFluidState(adjacent).isEmpty()) return TFCEvents.Action.PASS;
        final BlockState original = level.getBlockState(pos);
        final TFCEvents.Action decision = intercept(level, pos, original, face, player, tool, strong);
        if (decision != TFCEvents.Action.PASS) return decision;
        return ignite(level, pos, original, adjacent, face, player, strong, chance) ? TFCEvents.Action.HANDLED : TFCEvents.Action.PASS;
    }

    static TFCEvents.Action intercept(ServerLevel level, BlockPos pos, BlockState original, Direction face, Player player, ItemStack tool, boolean strong)
    {
        final TFCEvents.Action decision = TFCEvents.START_FIRE.invoker().start(level, pos.immutable(), original, face, player, tool, strong);
        if (decision == TFCEvents.Action.HANDLED) lit(player, original);
        return decision;
    }

    private static boolean ignite(ServerLevel level, BlockPos pos, BlockState original, BlockPos adjacent, Direction face, Player player, boolean strong, float chance)
    {
        if(Torches.light(level,pos) || special(level,pos,player)) return lit(player,original);
        if(strong)
        {
            if(PowderKeg.light(level,pos,player)) return lit(player,original);
            if(Forge.ignite(level,pos)) return lit(player,original);
            if(LogPiles.light(level,pos)) return lit(player,original);
            if(Firebox.light(level,pos)) return lit(player,original);
            if(BlastFurnace.light(level,pos)) return lit(player,original);
            if(level.getBlockEntity(pos) instanceof FirepitData pit && pit.light(level)) return lit(player,original);
            if(level.getBlockState(pos).getBlock() instanceof PotteryKiln && PotteryKiln.light(level,pos)) return lit(player,original);
            if(chance>=0)
            {
                Pottery.FirepitResult made=Firepit.light(level,adjacent,player,chance);
                if(made!=Pottery.FirepitResult.PASS) return made==Pottery.FirepitResult.SUCCESS;
            }
            BlockState state=level.getBlockState(pos);
            BlockPos fire=state.isCollisionShapeFullBlock(level,pos) ? adjacent : pos;
            if(fire.equals(pos))
            {
                var fuel=FlammableBlockRegistry.getDefaultInstance().get(state.getBlock());
                if(fuel!=null && fuel.getBurnOdds()>0 && (state.canBeReplaced() || state.getCollisionShape(level,pos).isEmpty())) level.destroyBlock(pos,false);
            }
            if(BaseFireBlock.canBePlacedAt(level,fire,face))
            { level.setBlock(fire,BaseFireBlock.getState(level,fire),Block.UPDATE_ALL); return true; }
        }
        return false;
    }
    private static boolean lit(Player player,BlockState original)
    { if(player instanceof net.minecraft.server.level.ServerPlayer server) StoneAdvancements.lit(server,original); return true; }
    private FiremakingTargets() {}
}
