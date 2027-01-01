/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.dries007.tfc.fabric.config.TFCConfig;

@Mixin(EggItem.class)
abstract class EggItemMixin
{
    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void tfc$keepEgg(Level level, Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> result)
    {
        if ((Object) this == Items.EGG && !TFCConfig.server(level).enableVanillaEggThrowing.get())
            result.setReturnValue(InteractionResult.FAIL);
    }
}
