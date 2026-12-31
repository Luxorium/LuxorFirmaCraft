/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.dries007.tfc.fabric.WeatherPiles;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
@Mixin(ServerPlayerGameMode.class)
abstract class WeatherPileBreakMixin {
    @WrapOperation(method="destroyBlock", at=@At(value="INVOKE", target="Lnet/minecraft/server/level/ServerLevel;removeBlock(Lnet/minecraft/core/BlockPos;Z)Z"))
    private boolean tfc$preserveCoveredBlock(ServerLevel level, BlockPos pos, boolean moving, Operation<Boolean> original) {
        var state = level.getBlockState(pos);
        if (!WeatherPiles.isPile(state)) return original.call(level, pos, moving);
        boolean restored = WeatherPiles.breakPile(level, pos, state);
        return !WeatherPiles.isIce(state) && restored;
    }
}
