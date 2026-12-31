/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

@Mixin(VineBlock.class)
abstract class RulesVineMixin
{
    @Inject(method = "isAcceptableNeighbour", at = @At("HEAD"), cancellable = true)
    private static void lfc$leaves(BlockGetter level, BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir)
    { if (WorldRules.holdsVines(level.getBlockState(pos))) cir.setReturnValue(true); }
}
