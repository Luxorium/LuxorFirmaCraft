/* Adapted from TerraFirmaCraft, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import java.util.Collection;
import java.util.Set;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.dries007.tfc.fabric.SurvivalFood;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CreativeModeTab.class, priority = 500)
abstract class CreativeModeTabMixin
{
    @Shadow private Collection<ItemStack> displayItems;
    @Shadow private Set<ItemStack> displayItemsSearchTab;

    @ModifyReturnValue(method = "getIconItem", at = @At("RETURN"))
    private ItemStack tfc$icon(ItemStack stack)
    {
        return SurvivalFood.creativeDisplay(stack);
    }

    // Run after the creative events. Never edit a stack while it is used as a set key.
    @Inject(method = "buildContents", at = @At("RETURN"))
    private void tfc$displayFood(CreativeModeTab.ItemDisplayParameters parameters, CallbackInfo ci)
    {
        displayItems = tfc$displayCopies(displayItems);
        displayItemsSearchTab = tfc$displayCopies(displayItemsSearchTab);
    }

    @Unique
    private static Set<ItemStack> tfc$displayCopies(Collection<ItemStack> stacks)
    {
        final Set<ItemStack> result = ItemStackLinkedSet.createTypeAndComponentsSet();
        for (ItemStack stack : stacks) result.add(SurvivalFood.creativeDisplay(stack));
        return result;
    }
}
