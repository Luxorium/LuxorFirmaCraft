/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.dries007.tfc.fabric.RecipeContext;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ResultSlot.class)
abstract class RecipeRemainderContextMixin
{
    @WrapOperation(method = "onTake", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/inventory/ResultSlot;getRemainingItems(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Lnet/minecraft/core/NonNullList;"))
    private NonNullList<ItemStack> tfc$craftingRemainder(ResultSlot slot, CraftingInput input, Level level,
        Operation<NonNullList<ItemStack>> original, Player player, ItemStack result)
    {
        return RecipeContext.with(level, player, true, () -> original.call(slot, input, level));
    }
}
