/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.dries007.tfc.fabric.*;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/** A blowpipe sits at the mouth, lower and closer in than a spyglass at the eye. */
@Mixin(net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer.class)
abstract class BlowpipeMouthMixin
{
    @WrapOperation(method = "renderItemHeldToEye", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
    private void lfc$mouth(PoseStack pose, float x, float y, float z, Operation<Void> original,
        @Local(argsOnly = true) net.minecraft.client.renderer.entity.state.AvatarRenderState state, @Local(argsOnly = true) net.minecraft.world.entity.HumanoidArm arm)
    {
        final boolean pipe = BlowpipeItem.loaded(state.getUseItemStackForArm(arm));
        original.call(pose, pipe ? x * 0.92f : x, pipe ? -0.1625f : y, z);
    }
}
