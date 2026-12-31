/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import java.util.stream.Stream;
import net.dries007.tfc.fabric.SurvivalFood;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.ConsumableListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Consumable.class)
public abstract class SurvivalConsumableMixin
{
    @Inject(method = "canConsume", at = @At("HEAD"), cancellable = true)
    private void tfc$edibleDefinition(LivingEntity entity, ItemStack stack, CallbackInfoReturnable<Boolean> ci)
    {
        if (SurvivalFood.blocksConsumption(stack)) ci.setReturnValue(false);
    }

    @Redirect(method = "onConsume", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getAllOfType(Ljava/lang/Class;)Ljava/util/stream/Stream;"))
    private Stream<ConsumableListener> tfc$foodValues(ItemStack stack, Class<?> type)
    {
        return SurvivalFood.consumeListeners(stack);
    }
}
