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

@Mixin(net.minecraft.world.entity.animal.frog.Tadpole.class)
abstract class RulesTadpoleMixin
{
    @Inject(method = "isFood", at = @At("HEAD"), cancellable = true)
    private void lfc$notFed(CallbackInfoReturnable<Boolean> cir) { cir.setReturnValue(false); }
    @Inject(method = "ageUp()V", at = @At("HEAD"), cancellable = true)
    private void lfc$growUp(CallbackInfo ci) { if (WorldRules.growTadpole((net.minecraft.world.entity.animal.frog.Tadpole) (Object) this)) ci.cancel(); }
}
