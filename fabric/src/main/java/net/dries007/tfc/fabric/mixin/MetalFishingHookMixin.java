/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(FishingHook.class)
abstract class MetalFishingHookMixin
{
    // Vanilla checks the one vanilla rod item by identity, so a custom rod's
    // bobber otherwise disappears immediately on its first server tick.
    @Redirect(method = "shouldStopFishing", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;is(Ljava/lang/Object;)Z"))
    private boolean tfc$isFishingRod(ItemStack stack, Object vanillaRod)
    {
        return stack.getItem() == vanillaRod || stack.getItem() instanceof FishingRodItem;
    }
}
