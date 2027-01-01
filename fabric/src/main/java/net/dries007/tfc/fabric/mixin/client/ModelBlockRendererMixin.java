/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import net.dries007.tfc.fabric.FoliageBlock;

@Mixin(ModelBlockRenderer.class)
abstract class ModelBlockRendererMixin
{
    // Both the vanilla and Sodium chunk builders consult this method in 26.4.
    @ModifyReturnValue(method = "forceOpaque", at = @At("RETURN"))
    private static boolean tfc$opaqueLeaves(boolean original, boolean cutoutLeaves, BlockState state)
    {
        return original || (!cutoutLeaves && state.getBlock() instanceof FoliageBlock);
    }
}
