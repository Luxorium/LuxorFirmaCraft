/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.dries007.tfc.fabric.SurvivalClient;
import net.dries007.tfc.fabric.config.TFCConfig;

/** Apply a tint only to untinted model layers, before vanilla or Sodium draws the extracted item. */
@Mixin(CuboidItemModelWrapper.class)
abstract class FoodTintMixin
{
    @Inject(method = "update", at = @At("TAIL"))
    private void tfc$food(CallbackInfo ci, @Local(argsOnly = true) ItemStack stack,
        @Local(argsOnly = true) ItemStackRenderState state, @Local ItemStackRenderState.LayerRenderState layer)
    {
        if (layer.tintLayers().isEmpty() && SurvivalClient.rotten(stack))
        {
            int color = TFCConfig.CLIENT.foodExpiryOverlayColor.get();
            layer.tintLayers().add(color);
            state.appendModelIdentityElement(color);
        }
    }
}
