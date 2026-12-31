/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin.shaders;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.dries007.tfc.fabric.ShaderBlocks;

/** Shader packs list blocks by name. Gives TFC blocks the number the pack chose for their vanilla counterpart. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.shaderpack.materialmap.BlockMaterialMapping", remap = false)
public abstract class IrisBlockIdsMixin
{
    @Inject(method = "createBlockStateIdMap", at = @At("RETURN"))
    private static void tfc$addCounterparts(CallbackInfoReturnable<Object2IntMap<BlockState>> cir)
    {
        ShaderBlocks.addTo(cir.getReturnValue());
    }
}
