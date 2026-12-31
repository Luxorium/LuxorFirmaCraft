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

/** In first person a blowpipe in use points straight ahead. */
@Mixin(net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer.class)
abstract class BlowpipeHandMixin
{
    @WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;applyItemArmTransform(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/HumanoidArm;F)V"))
    private void lfc$pipe(@Coerce Object self, PoseStack pose, net.minecraft.world.entity.HumanoidArm arm, float equip, Operation<Void> original, @Local(argsOnly = true) ItemStack stack)
    {
        final var player = net.minecraft.client.Minecraft.getInstance().player;
        if (stack.getItem() instanceof BlowpipeItem && player != null && player.isUsingItem() && player.getUseItemRemainingTicks() > 0 && player.getUseItem().getItem() == stack.getItem()) pose.translate(0f, -0.125f, 0f);
        else original.call(self, pose, arm, equip);
    }
}
