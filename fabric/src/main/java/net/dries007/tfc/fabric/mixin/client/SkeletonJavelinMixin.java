/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import net.dries007.tfc.fabric.JavelinAttackGoal;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

@Mixin(net.minecraft.client.renderer.entity.AbstractSkeletonRenderer.class)
abstract class SkeletonJavelinMixin
{
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/monster/skeleton/AbstractSkeleton;Lnet/minecraft/client/renderer/entity/state/SkeletonRenderState;F)V", at = @At("TAIL"))
    private void lfc$aims(net.minecraft.world.entity.monster.skeleton.AbstractSkeleton skeleton, net.minecraft.client.renderer.entity.state.SkeletonRenderState state, float partial, CallbackInfo ci)
    { if (JavelinAttackGoal.isJavelin(skeleton.getMainHandItem())) state.isHoldingBow = true; }

    @Inject(method = "getArmPose(Lnet/minecraft/world/entity/monster/skeleton/AbstractSkeleton;Lnet/minecraft/world/entity/HumanoidArm;)Lnet/minecraft/client/model/HumanoidModel$ArmPose;", at = @At("HEAD"), cancellable = true)
    private void lfc$throws(net.minecraft.world.entity.monster.skeleton.AbstractSkeleton skeleton, net.minecraft.world.entity.HumanoidArm arm,
        CallbackInfoReturnable<net.minecraft.client.model.HumanoidModel.ArmPose> cir)
    {
        if (skeleton.isAggressive() && skeleton.getMainArm() == arm && JavelinAttackGoal.isJavelin(skeleton.getMainHandItem()))
            cir.setReturnValue(net.minecraft.client.model.HumanoidModel.ArmPose.THROW_TRIDENT);
    }
}
