/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorageUtil;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.phys.BlockHitResult;

/** Source pickup and block storage interaction for jugs and TFC glass bottles. */
final class JugWorldTransfer
{
    static boolean transfer(ServerLevel level, Player player, InteractionHand hand, BlockHitResult hit)
    {
        final var pos = hit.getBlockPos();
        if (!level.mayInteract(player, pos)) return false;
        final var state = level.getBlockState(pos);
        final var fluid = state.getFluidState();
        final var content = PotteryJug.content(player.getItemInHand(hand));
        if (content.amount() == 0 && !content.blocked() && fluid.isSource() && state.getBlock() instanceof BucketPickup pickup)
        {
            final FluidVariant variant = FluidVariant.of(fluid.getType());
            if (PotteryJug.canContain(variant))
            {
                final var context = ContainerItemContext.forPlayerInteraction(player, hand);
                final var storage = context.find(FluidStorage.ITEM);
                if (storage == null) return false;
                try (Transaction tx = Transaction.openOuter())
                {
                    if (storage.insert(variant, net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET, tx) == 0) return false;
                    // Like the original TFC handler, taking any amount consumes the source.
                    // Item changes remain provisional until the world pickup succeeds.
                    final ItemStack bucket = pickup.pickupBlock(player, level, pos, state);
                    if (bucket.isEmpty()) return false;
                    tx.commit();
                }
                level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, 1f, 1f);
                return true;
            }
        }
        if (level.getBlockEntity(pos) != null)
        {
            final var storage = FluidStorage.SIDED.find(level, pos, hit.getDirection());
            return storage != null && FluidStorageUtil.interactWithFluidStorage(storage, player, hand);
        }
        return false;
    }
    private JugWorldTransfer() {}
}
