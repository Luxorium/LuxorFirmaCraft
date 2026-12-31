/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric.mixin;

import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.dries007.tfc.fabric.Geology;

@Mixin(RandomState.class)
abstract class RegionSeedMixin
{
    @Inject(method = "createForGenerator", at = @At("HEAD"))
    private static void tfc$bindBiomes(HolderGetter<NormalNoise> noises, long seed, ChunkGenerator generator,
                                       LevelHeightAccessor height, CallbackInfoReturnable<RandomState> callback)
    {
        Geology.bindBiomes(generator, seed);
    }
}
