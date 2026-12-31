/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;

final class GeologyGroundcover implements Feature
{
    static final MapCodec<GeologyGroundcover> CODEC = BuiltInRegistries.BLOCK.byNameCodec().fieldOf("block")
        .xmap(GeologyGroundcover::new, feature -> feature.block);
    private static final TagKey<Block> REPLACEABLE = TagKey.create(Registries.BLOCK, LFC.id("single_block_replaceable"));
    private final Block block;
    GeologyGroundcover(Block block) { this.block = block; }
    static void register() { Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("geology_groundcover"), CODEC); }
    @Override public MapCodec<GeologyGroundcover> codec() { return CODEC; }
    @Override public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos)
    {
        if (!level.isInsideBuildHeight(pos.getY()) || !level.ensureCanWrite(pos)) return false;
        final BlockState existing = level.getBlockState(pos), state = block.defaultBlockState();
        if ((!StoneFalling.isAirOrEmptyFluid(existing) && !existing.is(REPLACEABLE)) || !state.canSurvive(level, pos)) return false;
        level.setBlock(pos, state, 2);
        return true;
    }
}
