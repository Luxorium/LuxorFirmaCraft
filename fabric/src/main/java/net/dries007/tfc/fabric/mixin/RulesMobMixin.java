/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.config.TFCConfig;
import net.dries007.tfc.fabric.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

@Mixin(net.minecraft.world.entity.Mob.class)
abstract class RulesMobMixin
{
    @Inject(method = "getEquipmentForSlot", at = @At("HEAD"), cancellable = true)
    private static void lfc$metalArmor(net.minecraft.world.entity.EquipmentSlot slot, int type, CallbackInfoReturnable<net.minecraft.world.item.Item> cir)
    { if (!TFCConfig.SERVER.enableVanillaMobsSpawningWithVanillaEquipment.get()) cir.setReturnValue(WorldRules.equipment(slot)); }

    @Inject(method = "populateDefaultEquipmentEnchantments", at = @At("HEAD"), cancellable = true)
    private void lfc$noEnchantments(CallbackInfo ci) { if (!TFCConfig.SERVER.enableVanillaMobsSpawningWithEnchantments.get()) ci.cancel(); }

    private BlockPos lfc$eyes()
    {
        final var mob = (net.minecraft.world.entity.Mob) (Object) this;
        return BlockPos.containing(mob.getX(), mob.getEyeY(), mob.getZ());
    }

    @WrapOperation(method = "isSunBurnTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;getValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/world/phys/Vec3;)Ljava/lang/Object;"))
    private Object lfc$localDay(net.minecraft.world.attribute.EnvironmentAttributeSystem system, net.minecraft.world.attribute.EnvironmentAttribute<?> attribute,
        net.minecraft.world.phys.Vec3 pos, Operation<Object> original)
    {
        final var level = ((net.minecraft.world.entity.Mob) (Object) this).level();
        return Solar.managed(level) ? (Object) WorldRules.burnsInDaylight((ServerLevel) level, lfc$eyes()) : original.call(system, attribute, pos);
    }

    @WrapOperation(method = "isSunBurnTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Mob;getLightLevelDependentMagicValue()F"))
    private float lfc$localLight(net.minecraft.world.entity.Mob mob, Operation<Float> original)
    {
        if (!Solar.managed(mob.level())) return original.call(mob);
        final BlockPos pos = lfc$eyes();
        final float light = mob.level().getMaxLocalRawBrightness(pos, Solar.skyDarken((ServerLevel) mob.level(), pos)) / 15f;
        return net.minecraft.util.Mth.lerp(mob.level().dimensionType().ambientLight(), light / (4f - 3f * light), 1f);
    }
}
