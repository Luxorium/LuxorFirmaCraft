/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import net.dries007.tfc.fabric.PhysicalResistance;

@Mixin(LivingEntity.class)
abstract class PhysicalResistanceMixin
{
    @ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
    private float tfc$resistance(float amount, ServerLevel level, DamageSource source, float originalAmount)
    {
        return PhysicalResistance.apply((LivingEntity) (Object) this, source, amount);
    }
}
