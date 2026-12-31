/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.MovementSlow;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
abstract class EntityMovementMixin
{
    @Inject(method = "applyEffectsFromBlocks()V", at = @At("HEAD"))
    private void lfc$slowInsidePlants(CallbackInfo ci)
    {
        if ((Object) this instanceof LivingEntity living) MovementSlow.apply(living);
    }
}
