/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import java.util.function.Predicate;
import net.dries007.tfc.fabric.TFCHeightmaps;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Heightmap.Types.class)
abstract class TFCHeightmapTypesMixin
{
    @Inject(method = "isOpaque", at = @At("RETURN"), cancellable = true)
    private void tfc$legacyMotionPredicate(CallbackInfoReturnable<Predicate<BlockState>> cir)
    {
        cir.setReturnValue(TFCHeightmaps.adapt((Heightmap.Types) (Object) this, cir.getReturnValue()));
    }
}
