/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.PortFishingHook;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FishingHook.class)
abstract class FishingHookMixin
{
    @Inject(method="shouldStopFishing",at=@At("HEAD"),cancellable=true)
    private void lfc$rod(Player player,CallbackInfoReturnable<Boolean> result)
    { if ((Object)this instanceof PortFishingHook hook) result.setReturnValue(hook.stopIfInvalid(player)); }
    @Inject(method="catchingFish",at=@At("HEAD"),cancellable=true)
    private void lfc$noVanillaLoot(BlockPos pos,CallbackInfo info)
    { if ((Object)this instanceof PortFishingHook) info.cancel(); }
    @ModifyArg(method="tick",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/material/FluidState;is(Lnet/minecraft/tags/TagKey;)Z"))
    private TagKey<Fluid> lfc$water(TagKey<Fluid> tag)
    { return (Object)this instanceof PortFishingHook ? TagKey.create(Registries.FLUID,Identifier.parse("tfc:any_infinite_water")) : tag; }
}
