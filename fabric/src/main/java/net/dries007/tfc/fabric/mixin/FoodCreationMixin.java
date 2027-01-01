package net.dries007.tfc.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.component.DataComponentMap;
import net.dries007.tfc.fabric.SurvivalFood;
import net.minecraft.core.Holder;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Food gets its creation date when it is made, so loot and machine outputs age inside containers too. */
@Mixin(ItemStack.class)
abstract class FoodCreationMixin
{
    // A stack created before component defaults were installed can still hold the old prototype.
    @WrapOperation(method = "copy", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/component/PatchedDataComponentMap;copy()Lnet/minecraft/core/component/PatchedDataComponentMap;"))
    private PatchedDataComponentMap tfc$copyComponents(PatchedDataComponentMap map, Operation<PatchedDataComponentMap> original)
    {
        final DataComponentMap prototype = ((ItemStack) (Object) this).getPrototype();
        return ((PatchedDataComponentMapAccessor) (Object) map).tfc$prototype() == prototype
            ? original.call(map)
            : PatchedDataComponentMap.fromPatch(prototype, map.asPatch());
    }

    @Inject(method = "<init>(Lnet/minecraft/core/Holder;ILnet/minecraft/core/component/PatchedDataComponentMap;)V", at = @At("TAIL"))
    private void tfc$dateNewFood(Holder<Item> item, int count, PatchedDataComponentMap components, CallbackInfo ci)
    {
        SurvivalFood.created((ItemStack) (Object) this, components);
    }
}
