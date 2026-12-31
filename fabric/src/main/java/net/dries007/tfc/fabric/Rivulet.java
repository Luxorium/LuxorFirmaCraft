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
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.dries007.tfc.fabric.world.Seed;
import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.dries007.tfc.fabric.world.biome.TFCBiomes;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoise;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoiseSampler;

/** TFC's downhill branching rivulet and its original final placement filters. */
public record Rivulet(List<Rivulet.Mapping> states, Optional<Rivulet.Filter> placementFilter) implements Feature
{
    private static final Codec<BlockState> STATE = Codec.either(BuiltInRegistries.BLOCK.byNameCodec(), BlockState.CODEC)
        .xmap(e -> e.map(Block::defaultBlockState, s -> s), s -> Either.right(s));
    static final MapCodec<Rivulet> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Mapping.CODEC.listOf().fieldOf("states").forGetter(Rivulet::states),
        Filter.CODEC.optionalFieldOf("placement_filter").forGetter(Rivulet::placementFilter)
    ).apply(i, Rivulet::new));

    record Mapping(Block replace, BlockState with)
    {
        static final Codec<Mapping> CODEC = RecordCodecBuilder.create(i -> i.group(
            BuiltInRegistries.BLOCK.byNameCodec().fieldOf("replace").forGetter(Mapping::replace),
            STATE.fieldOf("with").forGetter(Mapping::with)
        ).apply(i, Mapping::new));
    }
    record Filter(String kind, float minEasing, float maxEasing, int minDistance, int maxDistance)
    {
        static final Codec<Filter> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("kind").forGetter(Filter::kind),
            Codec.floatRange(0, 1).optionalFieldOf("min_easing", 0f).forGetter(Filter::minEasing),
            Codec.floatRange(0, 1).optionalFieldOf("max_easing", 1f).forGetter(Filter::maxEasing),
            Codec.INT.optionalFieldOf("min_distance", Integer.MIN_VALUE).forGetter(Filter::minDistance),
            Codec.INT.optionalFieldOf("max_distance", Integer.MAX_VALUE).forGetter(Filter::maxDistance)
        ).apply(i, Filter::new));
    }
    static void register() { Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("hydro_rivulet"), CODEC); }
    @Override public MapCodec<Rivulet> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos)
    {
        if (!(generator instanceof TFCChunkGenerator) || !allowed(level, pos)) return false;
        return generate(level, random, pos);
    }

    boolean generate(WorldGenLevel level, RandomSource random, BlockPos pos)
    {
        final ChunkPos chunk = ChunkPos.containing(pos);
        final int minX = chunk.getMinBlockX() - 14, maxX = chunk.getMaxBlockX() + 14;
        final int minZ = chunk.getMinBlockZ() - 14, maxZ = chunk.getMaxBlockZ() + 14;
        final Set<BlockPos> chosen = new HashSet<>();
        final ArrayDeque<BlockPos> branches = new ArrayDeque<>();
        final BlockPos start = new BlockPos(pos.getX(), level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, pos.getX(), pos.getZ()), pos.getZ());
        if (!level.getFluidState(start.below()).isEmpty()) return false;
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        branches.add(start);
        boolean main = true;
        while (!branches.isEmpty())
        {
            final BlockPos branch = branches.removeFirst();
            int maxLength = 5 + random.nextInt(8);
            if (main) { main = false; maxLength += 12; }
            BlockPos last = branch;
            for (int i = 0; i < maxLength; i++)
            {
                chosen.add(branch);
                Direction selected = null;
                int selectedHeight = 0, options = 0;
                for (Direction direction : Direction.Plane.HORIZONTAL)
                {
                    cursor.set(last).move(direction);
                    if (cursor.getX() < minX || cursor.getX() > maxX || cursor.getZ() < minZ || cursor.getZ() > maxZ
                        || !level.getFluidState(cursor.below()).isEmpty()) continue;
                    final int height = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, cursor.getX(), cursor.getZ());
                    if (height <= cursor.getY())
                    {
                        cursor.setY(height - 1);
                        if (level.getBlockState(cursor).isSolid())
                        {
                            options++;
                            if (selected == null || random.nextInt(options) == 0)
                            { selectedHeight = height; selected = direction; }
                        }
                    }
                }
                if (options == 0) break;
                if (options > 1 && random.nextInt(3) == 0) branches.add(last);
                cursor.set(last).move(selected).setY(selectedHeight);
                if (!chosen.contains(cursor) && level.getFluidState(cursor.below()).isEmpty())
                { last = cursor.immutable(); chosen.add(last); }
                else break;
            }
        }
        if (chosen.isEmpty()) return false;
        for (BlockPos selected : chosen)
        {
            cursor.set(selected);
            while (!StoneFalling.isAirOrEmptyFluid(level.getBlockState(cursor)))
            {
                setBlock(level, cursor, replacement(level, cursor));
                cursor.move(Direction.UP);
            }
            cursor.set(selected).move(Direction.DOWN);
            setBlock(level, cursor, replacement(level, cursor));
            cursor.move(Direction.DOWN);
            final Block block = level.getBlockState(cursor).getBlock();
            for (Mapping mapping : states) if (mapping.replace() == block)
            {
                setBlock(level, cursor, mapping.with());
                cursor.move(Direction.DOWN);
                setBlock(level, cursor, mapping.with());
                break;
            }
        }
        return true;
    }

    private boolean allowed(WorldGenLevel level, BlockPos pos)
    {
        if (placementFilter.isEmpty()) return true;
        final Filter filter = placementFilter.get();
        final long seed = level.getSeed();
        if (filter.kind().equals("ocean_ridge"))
        {
            final double distance = BiomeNoise.getOceanRidgeWarpedEdgeDistanceAndScale(pos.getX(), pos.getZ(), seed, false).x;
            return filter.minDistance() <= distance && distance <= filter.maxDistance();
        }
        final CenteredFeatureNoiseSampler sampler = switch (filter.kind()) {
            case "volcano" -> CenteredFeatureNoise.cinder(Seed.unsafeOf(seed));
            case "tuya" -> CenteredFeatureNoise.tuya(Seed.unsafeOf(seed));
            default -> null;
        };
        if (sampler == null) return false;
        final var key = level.getBiome(pos).unwrapKey();
        if (key.isEmpty()) return false;
        final var biome = TFCBiomes.extensions().getValue(key.get().identifier());
        if (biome == null || !sampler.isValidBiome(biome)) return false;
        final float easing = sampler.calculateEasing(pos, biome);
        return easing > filter.minEasing() && easing < filter.maxEasing();
    }

    private static BlockState replacement(WorldGenLevel level, BlockPos.MutableBlockPos cursor)
    {
        for (Direction direction : Direction.Plane.HORIZONTAL)
        {
            cursor.move(direction);
            final var fluid = level.getFluidState(cursor);
            cursor.move(direction.getOpposite());
            if (!fluid.isEmpty()) return fluid.createLegacyBlock();
        }
        return Blocks.AIR.defaultBlockState();
    }
}
