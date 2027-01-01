/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.dries007.tfc.fabric.*;
import net.minecraft.world.item.ItemStack;

@Mixin(ItemStack.class)
abstract class ItemBarMixin
{
    @ModifyReturnValue(method = "isBarVisible", at = @At("RETURN"))
    private boolean lfc$showBar(boolean original) { return original || !BarSystem.checking() && ItemLooksClient.barWidth((ItemStack) (Object) this) >= 0; }
    @ModifyReturnValue(method = "getBarWidth", at = @At("RETURN"))
    private int lfc$barWidth(int original) { final int width = BarSystem.checking() ? -1 : ItemLooksClient.barWidth((ItemStack) (Object) this); return width >= 0 ? width : original; }
    @ModifyReturnValue(method = "getBarColor", at = @At("RETURN"))
    private int lfc$barColor(int original) { return !BarSystem.checking() && ItemLooksClient.barWidth((ItemStack) (Object) this) >= 0 ? ItemLooksClient.barColor((ItemStack) (Object) this) : original; }
}
