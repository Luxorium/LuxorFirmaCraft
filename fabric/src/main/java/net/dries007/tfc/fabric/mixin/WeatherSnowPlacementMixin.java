/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;
import net.dries007.tfc.fabric.WeatherPiles;
import net.dries007.tfc.fabric.WorldRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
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
    @Inject(method = "canSurvive", at = @At("RETURN"), cancellable = true)
    private void tfc$singleLayerOnLeaves(BlockState state, LevelReader level, BlockPos pos, CallbackInfoReturnable<Boolean> cir)
    {
        if (!cir.getReturnValueZ() && state.getValue(SnowLayerBlock.LAYERS) == 1 && WorldRules.holdsVines(level.getBlockState(pos.below())))
            cir.setReturnValue(true);
    }

    @Inject(method = "updateShape", at = @At("RETURN"), cancellable = true)
    private void tfc$reduceUnsupportedLayers(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random, CallbackInfoReturnable<BlockState> cir)
    {
        if (cir.getReturnValue().is(Blocks.AIR) && state.getValue(SnowLayerBlock.LAYERS) > 1)
        {
            BlockState single = state.setValue(SnowLayerBlock.LAYERS, 1);
            if (single.canSurvive(level, pos)) cir.setReturnValue(single);
        }
    }

    @Inject(method = "getStateForPlacement", at = @At("HEAD"), cancellable = true)
    private void tfc$stackOnPile(BlockPlaceContext context, CallbackInfoReturnable<BlockState> cir)
    {
        BlockState existing = context.getLevel().getBlockState(context.getClickedPos());
        if (context.getItemInHand().is(Blocks.SNOW.asItem()) && existing.is(WeatherPiles.snow()))
            cir.setReturnValue(existing.setValue(SnowLayerBlock.LAYERS, Math.min(8, existing.getValue(SnowLayerBlock.LAYERS) + 1)));
    }
}
