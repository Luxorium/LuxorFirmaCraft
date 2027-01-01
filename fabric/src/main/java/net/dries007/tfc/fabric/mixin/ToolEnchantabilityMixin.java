/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
abstract class ToolEnchantabilityMixin
{
    // In 1.21.1 damageable tools could be enchantable with a table value of zero.
    // In 26.4.1 adding an ENCHANTABLE component always creates a positive table value.
    @Inject(method = "isEnchantable", at = @At("RETURN"), cancellable = true)
    private void tfc$toolEnchantability(CallbackInfoReturnable<Boolean> result)
    {
        final ItemStack stack = (ItemStack) (Object) this;
        final var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!id.getNamespace().equals("tfc")) return;

        final String path = id.getPath();
        if (path.startsWith("metal/horse_armor/"))
        {
            result.setReturnValue(false);
        }
        else if (!result.getReturnValueZ() && !stack.has(DataComponents.ENCHANTABLE) && (path.startsWith("metal/shears/") || switch (path)
        {
            case "bone_needle", "firestarter", "flint_and_pyrite", "handstone", "sandpaper", "spindle" -> true;
            default -> false;
        }))
        {
            result.setReturnValue(stack.isDamageableItem() && stack.getMaxStackSize() == 1 && !stack.isEnchanted());
        }
    }
}
