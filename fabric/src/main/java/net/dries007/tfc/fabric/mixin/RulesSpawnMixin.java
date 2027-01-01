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

@Mixin(net.minecraft.world.entity.SpawnPlacements.class)
abstract class RulesSpawnMixin
{
    @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "getPlacementType", at = @At("RETURN"))
    private static net.minecraft.world.entity.SpawnPlacementType tfc$water(net.minecraft.world.entity.SpawnPlacementType type)
    {
        return type == net.minecraft.world.entity.SpawnPlacementTypes.IN_WATER ? SpawnFauna.WATER : type;
    }

    @Inject(method = "checkSpawnRules", at = @At("HEAD"), cancellable = true)
    private static void lfc$undergroundOnly(net.minecraft.world.entity.EntityType<?> type, ServerLevelAccessor level, net.minecraft.world.entity.EntitySpawnReason reason,
        BlockPos pos, net.minecraft.util.RandomSource random, CallbackInfoReturnable<Boolean> cir)
    { if (WorldRules.blocksSpawn(type, level, reason, pos)) cir.setReturnValue(false); }
}
