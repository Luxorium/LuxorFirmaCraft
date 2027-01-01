/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin.client;

import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AmbientSoundHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.dries007.tfc.fabric.BubbleColumnAmbientSoundHandler;

@Mixin(LocalPlayer.class)
abstract class BubbleColumnPlayerMixin
{
    @Shadow @Final private List<AmbientSoundHandler> ambientSoundHandlers;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void lfc$addBubbleColumnSoundHandler(CallbackInfo ci)
    {
        ambientSoundHandlers.add(new BubbleColumnAmbientSoundHandler((LocalPlayer) (Object) this));
    }
}
