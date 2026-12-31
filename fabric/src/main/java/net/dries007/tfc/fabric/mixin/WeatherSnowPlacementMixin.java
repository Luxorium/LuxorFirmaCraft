/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;
import net.dries007.tfc.fabric.WeatherPiles;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
@Mixin(SnowLayerBlock.class)
abstract class WeatherSnowPlacementMixin
{
    @Inject(method = "getStateForPlacement", at = @At("HEAD"), cancellable = true)
    private void tfc$stackOnPile(BlockPlaceContext context, CallbackInfoReturnable<BlockState> cir)
    {
        BlockState existing = context.getLevel().getBlockState(context.getClickedPos());
        if (context.getItemInHand().is(Blocks.SNOW.asItem()) && existing.is(WeatherPiles.snow()))
            cir.setReturnValue(existing.setValue(SnowLayerBlock.LAYERS, Math.min(8, existing.getValue(SnowLayerBlock.LAYERS) + 1)));
    }
}
