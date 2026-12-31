/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.FluidState;
import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.dries007.tfc.fabric.world.placement.ClimatePlacement;

/** The TFC flood-fill lake and six-neighbor spring features. */
public final class Hydrology
{
    private static final TagKey<Block> CANCELS_LAKE = TagKey.create(Registries.BLOCK, LFC.id("cancels_flood_fill_lake"));
    private static final Codec<BlockState> STATE = Codec.either(BuiltInRegistries.BLOCK.byNameCodec(), BlockState.CODEC)
        .xmap(e -> e.map(Block::defaultBlockState, x -> x), s -> Either.right(s));

    public static void register()
    {
        Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("hydro_lake"), Lake.CODEC);
        Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("hydro_spring"), Spring.CODEC);
        VolcanicCenterPlacement.register();
        StratovolcanoCenterPlacement.register();
        Rivulet.register();
    }

    public record Lake(BlockState state, List<Fluid> replaceFluids, boolean overfill, Optional<ClimatePlacement> climate) implements Feature
    {
        static final MapCodec<Lake> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            STATE.fieldOf("state").forGetter(Lake::state),
            BuiltInRegistries.FLUID.byNameCodec().listOf().fieldOf("replace_fluids").forGetter(Lake::replaceFluids),
            Codec.BOOL.optionalFieldOf("overfill", false).forGetter(Lake::overfill),
            ClimatePlacement.CODEC.codec().optionalFieldOf("climate").forGetter(Lake::climate)
        ).apply(i, Lake::new));
        @Override public MapCodec<Lake> codec() { return CODEC; }
        @Override public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin)
        {
            if (!(generator instanceof TFCChunkGenerator) || !allows(level, origin, random, climate)) return false;
            final ChunkPos chunk = ChunkPos.containing(origin);
            final int minX = chunk.getMinBlockX() - 14, maxX = chunk.getMaxBlockX() + 14;
            final int minZ = chunk.getMinBlockZ() - 14, maxZ = chunk.getMaxBlockZ() + 14;
            final BlockPos.MutableBlockPos cursor = origin.mutable();
            while (level.isEmptyBlock(cursor) && cursor.getY() > 11) cursor.move(Direction.DOWN);
            final BlockPos start = cursor.above();
            final Set<BlockPos> filled = new HashSet<>();
            if (!layer(level, start, minX, maxX, minZ, maxZ, filled, cursor)) return false;
            if (overfill)
            {
                final Set<BlockPos> next = new HashSet<>(filled);
                BlockPos above = start.above();
                while (layer(level, above, minX, maxX, minZ, maxZ, next, cursor))
                {
                    filled.addAll(next);
                    above = above.above();
                }
            }
            if (filled.size() < 20) return false;
            final Fluid fluid = state.getFluidState().getType();
            for (BlockPos pos : filled)
            {
                level.setBlock(pos, state, 2);
                level.scheduleTick(pos, fluid, 0);
                cursor.set(pos).move(Direction.DOWN);
                if (!filled.contains(cursor))
                {
                    final BlockState below = level.getBlockState(cursor);
                    if (below.getBlock() instanceof SoilGrass soil) level.setBlock(cursor, soil.dirtState(), 2);
                }
            }
            return true;
        }
        private boolean layer(WorldGenLevel level, BlockPos start, int minX, int maxX, int minZ, int maxZ,
                              Set<BlockPos> filled, BlockPos.MutableBlockPos cursor)
        {
            if (!fillable(level.getBlockState(start))) return false;
            final ArrayDeque<BlockPos> queue = new ArrayDeque<>();
            final int maxY = start.getY();
            filled.add(start);
            queue.addFirst(start);
            while (!queue.isEmpty())
            {
                final BlockPos pos = queue.removeFirst();
                for (Direction direction : Direction.values())
                {
                    cursor.set(pos).move(direction);
                    if (filled.contains(cursor) || cursor.getY() > maxY) continue;
                    final BlockState neighbor = level.getBlockState(cursor);
                    if (fillable(neighbor))
                    {
                        if (cursor.getX() < minX || cursor.getX() > maxX || cursor.getZ() < minZ || cursor.getZ() > maxZ) return false;
                        final BlockPos next = cursor.immutable();
                        queue.addFirst(next);
                        filled.add(next);
                    }
                    else if (neighbor.is(CANCELS_LAKE)) return false;
                }
            }
            return !filled.isEmpty();
        }
        private boolean fillable(BlockState block)
        {
            // TFC foliage implements ILeavesBlock; its imported block tags carry that classification.
            final boolean leaves = block.is(BlockTags.LEAVES)
                && BuiltInRegistries.BLOCK.getKey(block.getBlock()).getNamespace().equals("tfc");
            final Fluid fluid = block.getFluidState().getType();
            return !block.isSolid() && !leaves && (fluid == Fluids.EMPTY || replaceFluids.contains(fluid));
        }
    }

    public record Spring(FluidState state, boolean requiresBlockBelow, int rockCount, int holeCount,
                         HolderSet<Block> validBlocks, Optional<ClimatePlacement> climate) implements Feature
    {
        static final MapCodec<Spring> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            FluidState.CODEC.fieldOf("state").forGetter(Spring::state),
            Codec.BOOL.optionalFieldOf("requires_block_below", true).forGetter(Spring::requiresBlockBelow),
            Codec.INT.optionalFieldOf("rock_count", 4).forGetter(Spring::rockCount),
            Codec.INT.optionalFieldOf("hole_count", 1).forGetter(Spring::holeCount),
            RegistryCodecs.holderSet(Registries.BLOCK).fieldOf("valid_blocks").forGetter(Spring::validBlocks),
            ClimatePlacement.CODEC.codec().optionalFieldOf("climate").forGetter(Spring::climate)
        ).apply(i, Spring::new));
        @Override public MapCodec<Spring> codec() { return CODEC; }
        @Override public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos)
        {
            if (!(generator instanceof TFCChunkGenerator tfc) || !allows(level, pos, random, climate)) return false;
            if (!level.getBlockState(pos.above()).is(validBlocks)) return false;
            if (requiresBlockBelow && !level.getBlockState(pos.below()).is(validBlocks)) return false;
            final BlockState at = level.getBlockState(pos);
            if (!at.isAir() && !at.is(validBlocks)) return false;
            int rock = 0, holes = 0;
            for (Direction direction : Direction.values())
            {
                final BlockState adjacent = level.getBlockState(pos.relative(direction));
                if (adjacent.is(validBlocks)) rock++;
                if (adjacent.isAir()) holes++;
            }
            if (rock != rockCount || holes != holeCount) return false;
            level.setBlock(pos, state.createLegacyBlock(), 2);
            level.scheduleTick(pos, state.getType(), 0);
            final BlockPos above = pos.above();
            final BlockState original = level.getBlockState(above);
            final BlockState hardened = tfc.region(level.getSeed()).layers.hardened(original.getBlock());
            if (hardened != null) level.setBlock(above, hardened, 2);
            return true;
        }
    }

    private static boolean allows(WorldGenLevel level, BlockPos pos, RandomSource random, Optional<ClimatePlacement> configured)
    {
        if (configured.isEmpty()) return true;
        final GeologyRegion region = Geology.region(level);
        final var fallback = region.environment(pos.getX(), pos.getZ());
        final var env = GeneratedChunkData.loaded(level, pos.getX(), pos.getZ(), fallback).orElse(fallback);
        final float u = (pos.getX() & 15) / 16f, v = (pos.getZ() & 15) / 16f;
        final float rain = env.rainfall().getValue(u, v);
        final float groundwater = Math.min(500f, rain + env.baseGroundwater().getValue(u, v));
        final float temperature = env.temperature().getValue(u, v) - Math.clamp((pos.getY() - BiomeNoise.SEA_LEVEL_Y) * .16225f, 0f, 17.822f);
        final int scale = region.settings == null ? GeologyRegion.SETTINGS.get("temperature_scale").getAsInt() : region.settings.temperatureScale();
        final float variance = env.rainfallVariance().getValue(u, v) * (SpawnFauna.north(pos.getZ(), scale) ? 1f : -1f);
        final ClimatePlacement rules = configured.get();
        return new Vegetation.Climate(temperature, groundwater, rain, variance, pos.getY(), env.forestType()).allows(rules, rules.isFuzzy(), random);
    }
    private Hydrology() {}
}
