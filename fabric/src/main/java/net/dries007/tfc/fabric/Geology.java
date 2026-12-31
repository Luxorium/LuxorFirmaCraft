/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.presets.WorldPreset;

import net.dries007.tfc.fabric.world.biome.RegionBiomeSource;

public final class Geology implements Feature
{
    public static final ResourceKey<WorldPreset> PRESET = ResourceKey.create(Registries.WORLD_PRESET, LFC.id("overworld"));
    private static final MapCodec<Geology> CODEC = Codec.STRING.listOf().fieldOf("veins").xmap(Geology::new, geology -> geology.names);

    public record Climate(float temperature, float rainfall, float rainfallVariance, float divergence) {}

    public static Climate climateAt(long seed, int x, int z)
    {
        return GeologyRegion.get(seed).climate(x, z);
    }

    public static void bindBiomes(ChunkGenerator generator, long seed)
    {
        if (generator instanceof TFCChunkGenerator tfc)
        {
            tfc.initialize(seed);
        }
        else if (generator.getBiomeSource() instanceof RegionBiomeSource source)
        {
            GeologyRegion.get(seed).bind(source);
        }
    }

    public static void register()
    {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> GeologyRegion.clear());
        Registry.register(BuiltInRegistries.CHUNK_GENERATOR, LFC.id("overworld"), TFCChunkGenerator.CODEC);
        Registry.register(BuiltInRegistries.BIOME_SOURCE, LFC.id("overworld"), RegionBiomeSource.CODEC);
        Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("geology"), CODEC);
    }

    static JsonObject template(String path)
    {
        try (var input = Geology.class.getResourceAsStream("/tfc/geology/" + path + ".json");
             var reader = new InputStreamReader(Objects.requireNonNull(input, path), StandardCharsets.UTF_8))
        {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private final List<String> names;
    private final List<GeologyVein> veins;
    private final GeologyLayers layers = GeologyRegion.LAYERS;

    private Geology(List<String> names)
    {
        this.names = names;
        this.veins = names.stream().map(GeologyVein::new).toList();
    }

    @Override
    public MapCodec<Geology> codec()
    {
        return CODEC;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin)
    {
        if (!(generator instanceof TFCChunkGenerator)) return false;
        final ChunkAccess chunk = level.getChunk(origin);
        // Never run the terrain pass on finished chunks, including via /place.
        if (chunk.getPersistedStatus().isAfter(ChunkStatus.FEATURES)) return false;
        final int x = chunk.getPos().getMinBlockX(), z = chunk.getPos().getMinBlockZ();
        final GeologyRegion region = GeologyRegion.get(level.getSeed());
        final GeologyLayers.Rock[] surface = layers.surface(region, chunk, x, z);
        GeologyVein.placeDeposits(level, chunk, random, layers, x, z);
        for (GeologyVein vein : veins)
        {
            vein.generate(level, chunk, random, x, z);
        }

        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 8; i++)
        {
            final int dx = random.nextInt(16), dz = random.nextInt(16);
            final int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x + dx, z + dz);
            cursor.set(x + dx, y, z + dz);
            if (level.isInsideBuildHeight(y) && surface[dx * 16 + dz] != null)
            {
                final boolean mossy = region.climate(x + dx, z + dz).rainfall() > 250f && random.nextBoolean() && chunk.getBlockState(cursor).isAir();
                placeLoose(level, cursor, surface[dx * 16 + dz], random, mossy);
            }
        }
        if (surface[8 * 16 + 8] != null && surface[8 * 16 + 8].id().equals("tuff"))
        {
            for (String path : List.of("groundcover/pumice", "groundcover/obsidian_shard"))
            {
                if (random.nextInt(3) != 0) continue;
                final BlockState state = LFC.block(path).defaultBlockState();
                for (int i = 0; i < 10; i++)
                {
                    final int px = x + random.nextInt(16), pz = z + random.nextInt(16);
                    final int py = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, px, pz);
                    if (level.isInsideBuildHeight(py)) placeOnGround(level, cursor.set(px, py, pz), state);
                }
            }
        }
        if (random.nextInt(20) == 0)
        {
            for (int i = 0; i < 25; i++)
            {
                cursor.set(x + random.nextInt(16), random.nextInt(-32, 60), z + random.nextInt(16));
                for (int j = 0; j < 12 && level.isInsideBuildHeight(cursor.getY()) && chunk.getBlockState(cursor).isAir(); j++)
                {
                    final GeologyLayers.Rock below = layers.rock(chunk.getBlockState(cursor.below()).getBlock());
                    if (below != null)
                    {
                        placeLoose(level, cursor, below, random, false);
                        break;
                    }
                    cursor.setY(cursor.getY() - 1);
                }
            }
        }
        return true;
    }

    private static void placeLoose(WorldGenLevel level, BlockPos pos, GeologyLayers.Rock rock, RandomSource random, boolean mossy)
    {
        final BlockState loose = (mossy ? rock.mossy() : rock.loose()).setValue(StoneLoose.COUNT, 1 + random.nextInt(2));
        placeOnGround(level, pos, loose);
    }

    static void placeOnGround(WorldGenLevel level, BlockPos pos, BlockState state)
    {
        final BlockState existing = level.getBlockState(pos);
        if (existing.is(Blocks.WATER) && existing.getFluidState().isSource() && state.hasProperty(BlockStateProperties.WATERLOGGED))
        {
            state = state.setValue(BlockStateProperties.WATERLOGGED, true);
        }
        else if (!existing.isAir()) return;

        if (!level.getBlockState(pos.below()).is(BlockTags.ICE) && state.canSurvive(level, pos))
        {
            level.setBlock(pos, state, 2);
        }
    }
}
