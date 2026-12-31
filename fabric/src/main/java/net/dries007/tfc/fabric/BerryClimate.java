/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.dries007.tfc.fabric.util.climate.ClimateRange;

final class BerryClimate
{
    private static final TagKey<net.minecraft.world.level.block.Block> MORE = TagKey.create(Registries.BLOCK, LFC.id("increases_soil_hydration"));
    private static final TagKey<net.minecraft.world.level.block.Block> LESS = TagKey.create(Registries.BLOCK, LFC.id("decreases_soil_hydration"));

    static boolean suitable(ServerLevel level, String name, boolean tree, BlockPos stem, BlockPos root)
    {
        final ClimateRange range = ClimateRange.MANAGER.get(LFC.id("plant/" + name + (tree ? "_tree" : "_bush")));
        if (range == null) return true;
        final var rootClimate = Geology.climateAt(level, root.getX(), root.getZ());
        final var stemClimate = Geology.climateAt(level, stem.getX(), stem.getZ());
        int hydration;
        if (fresh(level.getFluidState(root.above()))) hydration = 100;
        else
        {
            int rain = Math.clamp((int) (rootClimate.rainfall() / 10f), 0, 60), boost = 0;
            final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            water: for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = -1; y <= 0; y++)
            {
                if (Math.max(Math.abs(x), Math.abs(z)) - 2 * y < 5 && fresh(level.getFluidState(cursor.setWithOffset(root, x, y, z))))
                { boost = 40; break water; }
            }
            BlockState soil = level.getBlockState(root.below());
            String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(soil.getBlock()).getPath();
            float multiplier = soil.is(MORE) || path.startsWith("clay/") || path.startsWith("clay_grass/") ? 2f
                : soil.is(LESS) || soil.is(BlockTags.SAND) || path.startsWith("gravel/") ? 0.5f : 1f;
            hydration = Math.clamp((int) ((rain + boost) * multiplier), 0, 100);
        }
        return range.checkBoth(hydration, stemClimate.temperature(), false);
    }

    private static boolean fresh(FluidState state)
    {
        return state.is(FluidTags.WATER) && state.getType() != RiverWater.SALT && state.getType() != RiverWater.FLOWING_SALT;
    }
}
