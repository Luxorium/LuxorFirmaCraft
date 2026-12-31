/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.Survival;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.consume_effects.ClearAllStatusEffectsConsumeEffect;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClearAllStatusEffectsConsumeEffect.class)
public abstract class SurvivalMilkMixin
{
    @Inject(method = "apply", at = @At("HEAD"), cancellable = true)
    private void tfc$milkNutrition(Level level, ItemStack stack, LivingEntity entity, CallbackInfoReturnable<Boolean> cir)
    {
        if (stack.is(Items.MILK_BUCKET) && !Survival.vanillaMilk(entity)) cir.setReturnValue(false);
    }
}
