/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import net.dries007.tfc.fabric.Survival;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FoodData.class)
public abstract class SurvivalFoodDataMixin
{
    @Shadow private float exhaustionLevel;

    @Inject(method = "tick", at = @At("HEAD"))
    private void tfc$beforeTick(ServerPlayer player, CallbackInfo ci)
    {
        Survival.prepareFoodTick(player);
        Survival.beforeFoodTick(player, exhaustionLevel);
    }
    @Inject(method = "tick", at = @At("TAIL"))
    private void tfc$afterTick(ServerPlayer player, CallbackInfo ci)
    {
        Survival.afterFoodTick(player);
    }
}
