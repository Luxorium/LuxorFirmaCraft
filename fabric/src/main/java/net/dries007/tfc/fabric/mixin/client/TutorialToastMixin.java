/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import net.dries007.tfc.fabric.SurvivalHudConfig;
import net.minecraft.client.gui.components.toasts.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla's tutorial asks for things TFC does differently, so it stays quiet unless enabled. */
@Mixin(ToastManager.class)
abstract class TutorialToastMixin
{
    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void lfc$tutorial(Toast toast, CallbackInfo ci) { if (toast instanceof TutorialToast && !SurvivalHudConfig.tutorialToasts()) ci.cancel(); }
}
