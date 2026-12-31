/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.ForgingBonus;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class ForgingMiningMixin
{
    @Inject(method = "getDestroySpeed", at = @At("RETURN"), cancellable = true)
    private void tfc$forgingMining(CallbackInfoReturnable<Float> result)
    {
        result.setReturnValue(ForgingBonus.miningSpeed((Player) (Object) this, result.getReturnValueF()));
    }
}
