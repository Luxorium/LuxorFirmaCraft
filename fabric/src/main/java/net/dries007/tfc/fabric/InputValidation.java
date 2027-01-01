/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;

final class InputValidation
{
    static boolean blockEntity(Player player, BlockEntity entity)
    {
        final var level = player.level();
        if (entity == null || entity.isRemoved() || entity.getLevel() != level) return false;
        final BlockPos pos = entity.getBlockPos();
        return level.hasChunkAt(pos) && player.isWithinBlockInteractionRange(pos, 4)
            && level.mayInteract(player, pos) && level.getBlockEntity(pos) == entity;
    }
    private InputValidation() {}
}
