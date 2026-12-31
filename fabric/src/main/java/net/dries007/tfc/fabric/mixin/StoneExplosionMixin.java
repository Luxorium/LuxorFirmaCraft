/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

import java.util.List;
import net.dries007.tfc.fabric.StoneExplosion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerExplosion.class)
abstract class StoneExplosionMixin
{
    @Inject(method = "interactWithBlocks", at = @At("HEAD"))
    private void tfc$queueExplosionCollapse(List<BlockPos> positions, CallbackInfo ci)
    {
        ServerExplosion explosion = (ServerExplosion) (Object) this;
        StoneExplosion.queue(explosion.level(), BlockPos.containing(explosion.center()), positions);
    }
}
