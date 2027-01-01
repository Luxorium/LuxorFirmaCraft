/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.MoldItem;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
abstract class MoldStackMixin
{
    @Inject(method = {
        "<init>(Lnet/minecraft/core/Holder;ILnet/minecraft/core/component/PatchedDataComponentMap;)V",
        "applyComponents", "applyComponentsAndValidate"
    }, at = @At("RETURN"))
    private void tfc$loadedMold(CallbackInfo ci)
    {
        final ItemStack stack = (ItemStack) (Object) this;
        if (stack.getItem() instanceof MoldItem) MoldItem.updateLimit(stack, null);
    }

    @Inject(method = "set(Lnet/minecraft/core/component/DataComponentType;Ljava/lang/Object;)Ljava/lang/Object;", at = @At("RETURN"))
    private void tfc$setMold(DataComponentType<?> type, Object value, CallbackInfoReturnable<?> ci)
    {
        final ItemStack stack = (ItemStack) (Object) this;
        if (stack.getItem() instanceof MoldItem) MoldItem.updateLimit(stack, type);
    }

    @Inject(method = "set(Lnet/minecraft/core/component/TypedDataComponent;)Ljava/lang/Object;", at = @At("RETURN"))
    private void tfc$setTypedMold(TypedDataComponent<?> value, CallbackInfoReturnable<?> ci)
    {
        final ItemStack stack = (ItemStack) (Object) this;
        if (stack.getItem() instanceof MoldItem) MoldItem.updateLimit(stack, value.type());
    }

    @Inject(method = "remove", at = @At("RETURN"))
    private void tfc$clearMold(DataComponentType<?> type, CallbackInfoReturnable<?> ci)
    {
        final ItemStack stack = (ItemStack) (Object) this;
        if (stack.getItem() instanceof MoldItem) MoldItem.updateLimit(stack, type);
    }
}
