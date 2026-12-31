/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.ForgingBonus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LivingEntity.class)
abstract class ForgingCombatMixin
{
    @ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
    private float tfc$forgingDamage(float amount, ServerLevel level, DamageSource source, float originalAmount)
    {
        return ForgingBonus.damage(source, amount);
    }
}
