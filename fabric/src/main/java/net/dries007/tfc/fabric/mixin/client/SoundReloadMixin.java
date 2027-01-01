/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric.mixin.client;

import java.util.Set;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(SoundEngine.class)
abstract class SoundReloadMixin
{
    @Shadow @Final private SoundManager soundManager;
    @Shadow @Final private Set<Identifier> alreadyHadWarning;

    @ModifyArg(method = "lambda$reload$0", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundManager;getSoundEvent(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/sounds/WeighedSoundEvents;"), index = 0)
    private Identifier tfc$quietMissingVanillaSound(Identifier id)
    {
        if (id.getNamespace().equals("minecraft") && soundManager.getSoundEvent(id) == null)
        {
            alreadyHadWarning.add(id);
            return SoundEvents.FIRE_EXTINGUISH.location();
        }
        return id;
    }
}
