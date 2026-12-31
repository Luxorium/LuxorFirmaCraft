/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.dries007.tfc.fabric.Survival;
import net.dries007.tfc.fabric.SurvivalBurden;
import net.dries007.tfc.fabric.CalendarSystem;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Player.class)
public abstract class SurvivalPlayerMixin
{
    @Inject(method = "tick", at = @At("HEAD"))
    private void tfc$carryBurden(CallbackInfo ci)
    {
        if ((Object) this instanceof ServerPlayer player) SurvivalBurden.tick(player);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void tfc$readLegacyPlayer(ValueInput input, CallbackInfo ci)
    {
        if ((Object) this instanceof ServerPlayer player)
            Survival.importPlayer(player, input);
    }

    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/attribute/BedRule;canSleep(Lnet/minecraft/world/level/Level;)Z"))
    private boolean tfc$stayAsleep(BedRule rule, Level level)
    {
        return CalendarSystem.sleepAllowed((Player) (Object) this, rule);
    }

    @ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
    private float tfc$scaleExhaustion(float exhaustion)
    {
        return exhaustion * 0.4f;
    }

    @ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
    private float tfc$scaleDamage(float amount)
    {
        return Survival.scaleDamage((Player) (Object) this, amount);
    }
}
