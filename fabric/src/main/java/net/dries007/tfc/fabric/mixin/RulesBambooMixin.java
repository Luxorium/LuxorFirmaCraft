/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bamboo grows at the slow rate of TFC's other tall plants, plantLongGrowthChance. */
@Mixin(BambooStalkBlock.class)
abstract class RulesBambooMixin
{
    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void lfc$slowGrowth(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci)
    { if (random.nextFloat() > 0.03f) ci.cancel(); }
}
