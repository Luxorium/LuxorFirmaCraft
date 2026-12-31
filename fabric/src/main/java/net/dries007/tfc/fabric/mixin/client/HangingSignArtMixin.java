/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.dries007.tfc.fabric.*;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

/** Every chain metal has its own picture in the hanging sign editor. */
@Mixin(value = net.minecraft.client.gui.screens.inventory.HangingSignEditScreen.class, priority = 1500)
abstract class HangingSignArtMixin
{
    @Mutable @Shadow @Final private net.minecraft.resources.Identifier texture;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void lfc$metal(net.minecraft.world.level.block.entity.SignBlockEntity sign, net.minecraft.world.level.block.entity.SignTextSlot slot, boolean filter, CallbackInfo ci)
    {
        final var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(sign.getBlockState().getBlock());
        if (id.getNamespace().equals("tfc")) texture = id.withPath("textures/gui/hanging_signs/" + id.getPath().replaceFirst("^wood/(wall_)?hanging_sign/", "") + ".png");
    }
}
