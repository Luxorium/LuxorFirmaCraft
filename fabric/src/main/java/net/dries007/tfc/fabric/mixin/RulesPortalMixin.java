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

@Mixin(BaseFireBlock.class)
abstract class RulesPortalMixin
{
    @WrapOperation(method = "onPlace", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/portal/PortalShape;findEmptyPortalShape(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction$Axis;)Ljava/util/Optional;"))
    private java.util.Optional<net.minecraft.world.level.portal.PortalShape> lfc$noNetherPortals(LevelAccessor level, BlockPos pos, Direction.Axis axis,
        Operation<java.util.Optional<net.minecraft.world.level.portal.PortalShape>> original)
    {
        final var settings = level.isClientSide() ? net.dries007.tfc.fabric.config.TFCConfig.CLIENT_SERVER : net.dries007.tfc.fabric.config.TFCConfig.SERVER;
        return settings.enableNetherPortals.get() ? original.call(level, pos, axis) : java.util.Optional.empty();
    }
}
