/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;

/** How wet a soil block is, from 0 to 100, for crops, berry bushes and fruit trees on either side. */
final class SoilHydration
{
    private static final TagKey<Fluid> HYDRATING = TagKey.create(Registries.FLUID, LFC.id("hydrating"));
    private static final TagKey<Block> MORE = TagKey.create(Registries.BLOCK, LFC.id("increases_soil_hydration"));
    private static final TagKey<Block> LESS = TagKey.create(Registries.BLOCK, LFC.id("decreases_soil_hydration"));

    /** Hydration from rain alone, from 0 to 60. */
    static int rain(float rainfall) { return Math.clamp((int) (rainfall / 10f), 0, 60); }

    static int of(LevelReader level, BlockPos pos, int rain)
    {
        if (level.getFluidState(pos.above()).is(HYDRATING)) return 100;
        final BlockState below = level.getBlockState(pos.below());
        final float multiplier = below.is(MORE) ? 2f : below.is(LESS) ? 0.5f : 1f;
        return Math.clamp((int) ((rain + (nearWater(level, pos) ? 40 : 0)) * multiplier), 0, 100);
    }

    private static boolean nearWater(LevelReader level, BlockPos pos)
    {
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = -1; y <= 0; y++)
        {
            if (Math.max(Math.abs(x), Math.abs(z)) - 2 * y >= 5) continue;
            cursor.setWithOffset(pos, x, y, z);
            if (level.hasChunkAt(cursor) && level.getFluidState(cursor).is(HYDRATING)) return true;
        }
        return false;
    }
    private SoilHydration() {}
}
