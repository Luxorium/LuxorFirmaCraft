/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.Torches;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class TorchItemEntityMixin
{
    @Inject(method = "tick", at = @At("TAIL"))
    private void tfc$tickDroppedTorch(CallbackInfo callback)
    {
        Torches.tickDropped((ItemEntity) (Object) this);
        net.dries007.tfc.fabric.WorldRules.coolDropped((ItemEntity) (Object) this);
    }
}
