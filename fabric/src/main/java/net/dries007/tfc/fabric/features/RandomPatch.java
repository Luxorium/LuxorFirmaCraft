/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.features;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;

/** Keep the fixed number of attempts and the triangular offsets of a 1.21 random patch. */
final class RandomPatch extends Feature<RandomPatchConfiguration>
{
    RandomPatch(Codec<RandomPatchConfiguration> codec) { super(codec); }

    @Override public boolean place(FeaturePlaceContext<RandomPatchConfiguration> context)
    {
        final RandomPatchConfiguration config = context.config();
        final RandomSource random = context.random();
        final int width = config.xzSpread() + 1;
        final int height = config.ySpread() + 1;
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean placed = false;
        for (int i = 0; i < config.tries(); i++)
        {
            at.setWithOffset(context.origin(), random.nextInt(width) - random.nextInt(width),
                random.nextInt(height) - random.nextInt(height), random.nextInt(width) - random.nextInt(width));
            placed |= config.feature().value().place(context.level(), context.chunkGenerator(), random, at);
        }
        return placed;
    }
}
