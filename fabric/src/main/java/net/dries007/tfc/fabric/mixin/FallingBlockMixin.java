/* Adapted from TerraFirmaCraft, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.dries007.tfc.fabric.SoilLandslides;

@Mixin(FallingBlock.class)
abstract class FallingBlockMixin
{
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void tfc$landslide(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci)
    {
        if (SoilLandslides.replacesVanillaFall(level, pos, state)) ci.cancel();
    }
}
