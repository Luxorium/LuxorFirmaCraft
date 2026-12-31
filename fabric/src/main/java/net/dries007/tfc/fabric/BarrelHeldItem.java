/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorageUtil;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Portable barrels fill from the world or other storage before normal block placement. */
final class BarrelHeldItem extends BlockItem
{
    BarrelHeldItem(Block block, Properties properties) { super(block, properties); }
    @Override public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        var hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        return level instanceof ServerLevel server && hit.getType() == HitResult.Type.BLOCK && transfer(server, player, hand, hit)
            ? InteractionResult.SUCCESS : super.use(level, player, hand);
    }
    @Override public InteractionResult useOn(UseOnContext context)
    {
        Player player = context.getPlayer(); Level level = context.getLevel();
        if (player != null && level instanceof ServerLevel server)
        {
            var hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
            if (hit.getType() == HitResult.Type.BLOCK && transfer(server, player, context.getHand(), hit)) return InteractionResult.SUCCESS;
        }
        return super.useOn(context);
    }
    static boolean transfer(ServerLevel level, Player player, InteractionHand hand, BlockHitResult hit)
    {
        final var pos = hit.getBlockPos();
        if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, hit.getDirection(), player.getItemInHand(hand))) return false;
        final var state = level.getBlockState(pos); final var fluid = state.getFluidState();
        final var storage = ContainerItemContext.forPlayerInteraction(player, hand).find(FluidStorage.ITEM);
        if (storage == null) return false;
        var view = storage.iterator();
        if (view.hasNext() && view.next().isResourceBlank() && fluid.isSource() && state.getBlock() instanceof BucketPickup pickup)
        {
            var v = FluidVariant.of(fluid.getType());
            var key = BuiltInRegistries.FLUID.getKey(fluid.getType());
            final boolean water = key.equals(net.minecraft.resources.Identifier.withDefaultNamespace("water"))
                || key.equals(LFC.id("river_water")) || key.equals(LFC.id("spring_water")) || key.equals(LFC.id("salt_water"));
            final boolean aqueduct = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().startsWith("rock/aqueduct/");
            final boolean infinite = water && (state.getBlock() instanceof LiquidBlock || aqueduct)
                && level.getServer().getGameRules().get(GameRules.WATER_SOURCE_CONVERSION);
            try (Transaction tx = Transaction.openOuter())
            {
                long n = storage.insert(v, infinite ? Long.MAX_VALUE : FluidConstants.BUCKET, tx);
                if (n > 0 && (infinite || !pickup.pickupBlock(player, level, pos, state).isEmpty()))
                { tx.commit(); level.playSound(null, pos, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1, 1); return true; }
            }
        }
        var other = FluidStorage.SIDED.find(level, pos, hit.getDirection());
        return other != null && FluidStorageUtil.interactWithFluidStorage(other, player, hand);
    }
}
