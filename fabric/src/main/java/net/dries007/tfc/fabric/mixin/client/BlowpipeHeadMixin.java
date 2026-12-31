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

/** Other players raise a loaded blowpipe to their mouth. */
@Mixin(net.minecraft.client.renderer.entity.player.AvatarRenderer.class)
abstract class BlowpipeHeadMixin
{
    @WrapOperation(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;is(Ljava/lang/Object;)Z"))
    private boolean lfc$atHead(ItemStack stack, Object item, Operation<Boolean> original)
    { return original.call(stack, item) || item == net.minecraft.world.item.Items.SPYGLASS && BlowpipeItem.loaded(stack); }
}
