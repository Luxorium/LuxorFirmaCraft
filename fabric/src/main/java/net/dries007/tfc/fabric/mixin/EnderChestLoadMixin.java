/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Loads saved stacks whole, where setItem would trim those made before TFC's stack limits applied. */
@Mixin(PlayerEnderChestContainer.class)
abstract class EnderChestLoadMixin
{
    @WrapOperation(method = "fromSlots", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/PlayerEnderChestContainer;setItem(ILnet/minecraft/world/item/ItemStack;)V"))
    private void lfc$keepCount(PlayerEnderChestContainer chest, int slot, ItemStack stack, Operation<Void> original)
    { chest.getItems().set(slot, stack); }
}
