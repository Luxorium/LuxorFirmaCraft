/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;
import net.dries007.tfc.fabric.SurvivalBurden;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(LivingEntity.class)
abstract class SurvivalBurdenMovementMixin
{
    @Inject(method = "jumpFromGround", at = @At("TAIL"))
    private void tfc$stopBurdenedJump(CallbackInfo ci) { SurvivalBurden.afterJump((LivingEntity)(Object)this); }
    @ModifyArg(method = "travelInWater", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;moveRelative(FLnet/minecraft/world/phys/Vec3;)V"), index = 0)
    private float tfc$stopBurdenedSwimming(float speed) { return SurvivalBurden.swimSpeed((LivingEntity)(Object)this, speed); }
}
