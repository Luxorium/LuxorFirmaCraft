/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;

public record FeaturePlaceContext<C extends FeatureConfiguration>(WorldGenLevel level, ChunkGenerator chunkGenerator, RandomSource random, BlockPos origin, C config) {}
