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

@Mixin(ServerLevel.class)
abstract class RulesEntityJoinMixin
{
    @Inject(method = "addEntity", at = @At("HEAD"), cancellable = true)
    private void lfc$joining(net.minecraft.world.entity.Entity entity, CallbackInfoReturnable<Boolean> cir)
    { if (WorldRules.joining((ServerLevel) (Object) this, entity)) cir.setReturnValue(false); }
}
