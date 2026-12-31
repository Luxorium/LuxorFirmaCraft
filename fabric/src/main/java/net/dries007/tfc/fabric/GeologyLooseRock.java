/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;

/** Places the loose rock selected by the world's rock layers. */
final class GeologyLooseRock implements Feature
{
    // Surface and underground placements load separate entries in the feature registry.
    static final MapCodec<GeologyLooseRock> CODEC = MapCodec.unit(GeologyLooseRock::new);
    private static final TagKey<Block> REPLACEABLE = TagKey.create(Registries.BLOCK, LFC.id("single_block_replaceable"));

    static void register() { Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("geology_loose_rock"), CODEC); }
    @Override public MapCodec<GeologyLooseRock> codec() { return CODEC; }

    @Override public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos)
    {
        if (!(generator instanceof TFCChunkGenerator tfc) || !level.isInsideBuildHeight(pos.getY()) || !level.ensureCanWrite(pos)) return false;
        final GeologyRegion region = tfc.region(level.getSeed());
        final GeologyLayers.Rock rock = region.layers.column(region, pos.getX(), pos.getZ(), 0, 0, 0)[0];
        if (rock == null || rock.loose() == null) return false;
        final BlockState existing = level.getBlockState(pos);
        final var fallback = region.environment(pos.getX(), pos.getZ());
        final var climate = GeneratedChunkData.loaded(level, pos.getX(), pos.getZ(), fallback).orElse(fallback);
        final float rainfall = climate.rainfall().getValue((pos.getX() & 15) / 16f, (pos.getZ() & 15) / 16f);
        BlockState state = rock.mossy() != null && rainfall > 250f && random.nextBoolean() && existing.getFluidState().isEmpty()
            ? rock.mossy() : rock.loose();
        // Upstream groundcover accepts fresh or salt source water, but not the distinct river fluid.
        if (existing.getFluidState().getType() == RiverWater.RIVER) return false;
        state = StoneGroundFluid.fillForPlacement(state, existing.getFluidState());
        if (state == null || !state.hasProperty(StoneLoose.COUNT)) return false;
        if (!StoneFalling.isAirOrEmptyFluid(existing) && !existing.is(REPLACEABLE)) return false;
        if (!state.canSurvive(level, pos) || level.getBlockState(pos.below()).is(BlockTags.ICE)) return false;
        level.setBlock(pos, state.setValue(StoneLoose.COUNT, 1 + random.nextInt(2)), 3);
        return true;
    }
}
