/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.BitSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.dries007.tfc.fabric.world.biome.RegionBiomeSource;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.util.valueproviders.TrapezoidFloat;
import net.minecraft.util.valueproviders.UniformFloat;
import net.minecraft.util.valueproviders.VeryBiasedToBottomInt;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarverOutput;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.carver.CanyonWorldCarver;
import net.minecraft.world.level.levelgen.carver.CaveWorldCarver;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import net.minecraft.world.level.levelgen.heightproviders.UniformHeight;
import net.dries007.tfc.fabric.world.ChunkNoiseFiller;
import net.dries007.tfc.fabric.carver.CarverSettings;
import net.dries007.tfc.fabric.carver.TFCConfiguredCarver;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Reuses the current game's carver geometry with the 1.21 TFC configuration. */
public final class TerrainCarvers
{
    // The generated tag restores the 1.21 overworld carver list, including data pack changes.
    private static final TagKey<Block> REPLACEABLE = TagKey.create(Registries.BLOCK, Identifier.withDefaultNamespace("overworld_carver_replaceables"));

    static void apply(ChunkAccess chunk, ChunkNoiseFiller filler, long seed, NoiseSettings settings, int seaLevel, BitSet mask, RegionBiomeSource source)
    {
        final ChunkPos target = chunk.getPos();
        final var fork = new XoroshiroRandomSource(seed).forkPositional();
        final var context = new VerticalAnchor.Context(settings.minY(), settings.height(), seaLevel);
        final Output output = new Output(chunk, filler, settings, mask);
        for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++)
        {
            final ChunkPos origin = new ChunkPos(target.x() + dx, target.z() + dz);
            int i = 1;
            final var biome = source.getBiome(QuartPos.fromBlock(origin.getMinBlockX()), QuartPos.fromBlock(origin.getMinBlockZ()));
            for (var holder : biome.value().getGenerationSettings().getCarvers())
            {
                final WorldCarver carver = holder.value();
                final RandomSource random = fork.at(origin.x(), i++, origin.z());
                // The 1.21 TFC carvers used a strict comparison; 26.4's native
                // implementations accept equality as well.
                final boolean start = carver instanceof CaveWorldCarver cave ? random.nextFloat() < cave.probability()
                    : carver instanceof CanyonWorldCarver canyon ? random.nextFloat() < canyon.probability()
                    : carver.isStartChunk(random);
                if (!start) continue;
                output.configure(carver instanceof TFCConfiguredCarver tfc ? tfc.settings() : null, context);
                LegacyWorldgenMath.carving(true);
                try { carver.carve(context, random, target, origin, output); }
                finally { LegacyWorldgenMath.carving(false); }
            }
        }
    }

    static final class Output implements CarverOutput
    {
        private final ChunkAccess chunk;
        private final ChunkNoiseFiller filler;
        private final NoiseSettings settings;
        private final BitSet mask;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private CarverSettings configuration;
        private int lavaLevel;
        void configure(CarverSettings configuration, VerticalAnchor.Context context)
        {
            this.configuration = configuration;
            this.lavaLevel = configuration == null ? settings.minY() + 8 : configuration.lavaLevel().resolveY(context);
        }
        Output(ChunkAccess chunk, ChunkNoiseFiller filler, NoiseSettings settings, BitSet mask)
        { this.chunk = chunk; this.filler = filler; this.settings = settings; this.mask = mask; }
        @Override public int minY() { return settings.minY() + 1; }
        @Override public int maxY() { return settings.minY() + settings.height() - (chunk.isUpgrading() ? 1 : 8); }
        @Override public void carve(int x, int y, int z)
        {
            final int index = CaveMask.index(x, y, z, settings.minY());
            if (mask.get(index) && (configuration == null || !configuration.debug().enabled())) return;
            mask.set(index);
            final ChunkPos cp = chunk.getPos();
            pos.set(cp.getBlockX(x), y, cp.getBlockZ(z));
            final BlockState state = chunk.getBlockState(pos);
            if (configuration == null)
            {
                if (!replaceable(state)) return;
            }
            else if (!configuration.replaceable().contains(state.getBlock().builtInRegistryHolder()) && !configuration.debug().enabled()) return;
            BlockState replacement;
            if (y <= lavaLevel) replacement = Blocks.LAVA.defaultBlockState();
            else
            {
                replacement = filler.sampleCarverState(pos.getX(), y, pos.getZ());
                if (configuration != null && configuration.debug().enabled())
                {
                    final var debug = configuration.debug();
                    if (replacement == null) replacement = debug.barrier();
                    else if (replacement.is(Blocks.AIR)) replacement = debug.air();
                    else if (replacement.is(Blocks.WATER))
                    {
                        replacement = debug.water();
                        if (replacement.hasProperty(BlockStateProperties.WATERLOGGED)) replacement = replacement.setValue(BlockStateProperties.WATERLOGGED, true);
                    }
                    else if (replacement.is(Blocks.LAVA)) replacement = debug.lava();
                }
            }
            if (replacement != null) chunk.setBlockState(pos, replacement, 0);
        }
    }

    static boolean replaceable(BlockState state)
    {
        return state.is(REPLACEABLE);
    }

    private TerrainCarvers() {}
}
