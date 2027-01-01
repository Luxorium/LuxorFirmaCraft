/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** The original TFC inspection providers shared by Jade and The One Probe. */
final class InspectionTips
{
    @FunctionalInterface
    interface BlockTip
    {
        void display(Level level, BlockState state, BlockPos pos, @Nullable BlockEntity entity, Player player, Consumer<Component> tooltip);
    }

    @FunctionalInterface
    interface EntityTip
    {
        void display(Level level, Entity entity, Player player, Consumer<Component> tooltip);
    }

    @FunctionalInterface
    interface Blocks
    {
        void register(String name, BlockTip tooltip, Class<? extends Block> block);
    }

    @FunctionalInterface
    interface Entities
    {
        void register(String name, EntityTip tooltip, Class<? extends Entity> entity);
    }

    static void blocks(Blocks callback)
    {
        DeviceInspection.register(callback);
        FarmInspection.register(callback);
        MachineInspection.register(callback);
    }

    private InspectionTips() {}
}
