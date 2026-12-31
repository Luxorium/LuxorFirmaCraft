/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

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

@Mixin(net.minecraft.world.entity.monster.skeleton.AbstractSkeleton.class)
abstract class RulesSkeletonMixin extends net.minecraft.world.entity.monster.Monster
{
    @Shadow @Final private net.minecraft.world.entity.ai.goal.MeleeAttackGoal meleeGoal;
    private RulesSkeletonMixin() { super(null, null); }

    @Inject(method = "reassessWeaponGoal", at = @At("TAIL"))
    private void lfc$javelins(CallbackInfo ci)
    {
        if (level().isClientSide()) return;
        goalSelector.removeAllGoals(goal -> goal instanceof JavelinAttackGoal);
        if (!isHolding(JavelinAttackGoal::isJavelin)) return;
        goalSelector.removeGoal(meleeGoal);
        goalSelector.addGoal(4, new JavelinAttackGoal<>(this, 1, 15f));
    }
}
