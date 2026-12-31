/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.dries007.tfc.fabric.ForgingBonus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemStack.class)
abstract class ForgingDurabilityMixin
{
    @WrapOperation(method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/level/ServerPlayer;Ljava/util/function/Consumer;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;processDurabilityChange(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/level/ServerPlayer;)I"))
    private int tfc$forgingDurability(ItemStack stack, int amount, ServerLevel level, ServerPlayer player, Operation<Integer> original)
    {
        int damage = original.call(stack, amount, level, player);
        return damage > 0 ? ForgingBonus.applyLikeUnbreaking(stack, level.getRandom(), damage) : damage;
    }
}
