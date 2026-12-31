/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;

/** Converts a horizontal plain axle into a windmill with its first blade. */
final class MechanicalBlade extends Item
{
    MechanicalBlade(Properties properties) { super(properties); }
    @Override public InteractionResult useOn(UseOnContext context)
    {
        var level = context.getLevel(); var pos = context.getClickedPos(); var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof MechanicalAxle.Shaft axle) || axle.kind != Mechanical.Kind.AXLE || state.getValue(MechanicalAxle.AXIS) == Direction.Axis.Y)
            return InteractionResult.PASS;
        var axis = state.getValue(MechanicalAxle.AXIS); Player player = context.getPlayer();
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (MechanicalWindmill.obstructed(server, pos, axis))
        {
            if (player != null) player.sendOverlayMessage(Component.translatable("tfc.tooltip.windmill_not_enough_space"));
            return InteractionResult.FAIL;
        }
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (!path.startsWith("wood/axle/")) return InteractionResult.FAIL;
        String wood = path.substring("wood/axle/".length());
        var newState = LFC.block("wood/windmill/" + wood).defaultBlockState().setValue(MechanicalWindmill.AXIS, axis).setValue(MechanicalWindmill.COUNT, 1);
        if (!server.setBlockAndUpdate(pos, newState)) return InteractionResult.FAIL;
        if (!(server.getBlockEntity(pos) instanceof MechanicalWindmill.Data data))
        {
            server.setBlockAndUpdate(pos, state);
            return InteractionResult.FAIL;
        }
        ItemStack blade = context.getItemInHand().copyWithCount(1);
        if (!data.addBlade(blade)) { server.setBlockAndUpdate(pos, state); return InteractionResult.FAIL; }
        if (player == null || !player.isCreative()) context.getItemInHand().shrink(1);
        return InteractionResult.SUCCESS;
    }
}
