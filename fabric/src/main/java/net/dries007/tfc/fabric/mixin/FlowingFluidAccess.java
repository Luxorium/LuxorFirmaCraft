/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(FlowingFluid.class)
public interface FlowingFluidAccess
{
    @Invoker("canPassThroughWall") static boolean tfc$canPassThroughWall(Direction direction, BlockGetter level, BlockPos pos, BlockState state, BlockPos other, BlockState otherState) { throw new AssertionError(); }

    @Invoker("canConvertToSource") boolean tfc$canConvertToSource(ServerLevel level);

    @Invoker("getDropOff") int tfc$getDropOff(net.minecraft.world.level.LevelReader level);
}
