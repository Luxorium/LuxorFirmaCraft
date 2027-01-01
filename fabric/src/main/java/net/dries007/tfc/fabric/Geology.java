/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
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
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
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

import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.dries007.tfc.fabric.world.biome.RegionBiomeSource;
import net.dries007.tfc.fabric.world.chunkdata.LerpFloatLayer;

public final class Geology implements Feature
{
    public static final ResourceKey<WorldPreset> PRESET = ResourceKey.create(Registries.WORLD_PRESET, LFC.id("overworld"));
    public static ResourceKey<WorldPreset> defaultPreset()
    {
        final var id = net.minecraft.resources.Identifier.tryParse(TFCConfig.COMMON.defaultWorldPreset.get());
        return id == null || id.getPath().isBlank() ? PRESET : ResourceKey.create(Registries.WORLD_PRESET, id);
    }

    private static final MapCodec<Geology> CODEC = Codec.STRING.listOf().fieldOf("veins").xmap(Geology::new, geology -> geology.names);

    public record Climate(float temperature, float rainfall, float rainfallVariance, float divergence) {}

    public static Climate climateAt(long seed, int x, int z)
    {
        return GeologyRegion.get(seed).climate(x, z);
    }

    static GeologyRegion region(WorldGenLevel level)
    {
        if (level.getLevel() instanceof ServerLevel server && server.getChunkSource().getGenerator() instanceof TFCChunkGenerator tfc)
            return tfc.region(level.getSeed());
        return GeologyRegion.get(level.getSeed());
    }

    public static Climate climateAt(WorldGenLevel level, int x, int z)
    {
        final GeologyRegion region = region(level);
        final LegacyClimate legacy = LegacyClimate.loaded(level, x, z);
        final var fallback = region.environment(x, z);
        final float u = (x & 15) / 16f, v = (z & 15) / 16f;
        if (legacy != null) return legacy.climate(x, z, fallback.divergence().getValue(u, v));
        final var environment = GeneratedChunkData.loaded(level, x, z, fallback).orElse(fallback);
        return new Climate(environment.temperature().getValue(u, v), environment.rainfall().getValue(u, v),
            environment.rainfallVariance().getValue(u, v), environment.divergence().getValue(u, v));
    }

    public static float averageGroundwater(WorldGenLevel level, int x, int z)
    {
        final LegacyClimate legacy = LegacyClimate.loaded(level, x, z);
        if (legacy != null) return legacy.groundwater(x, z);
        final int chunkX = x & ~15, chunkZ = z & ~15;
        final var environment = region(level).environment(x, z);
        final var saved = GeneratedChunkData.loaded(level, x, z, environment);
        if (saved.isPresent())
        {
            final float u = (x & 15) / 16f, v = (z & 15) / 16f;
            return Math.min(500f, saved.get().rainfall().getValue(u, v) + saved.get().baseGroundwater().getValue(u, v));
        }
        final LerpFloatLayer base = environment.baseGroundwater();
        final LerpFloatLayer adjusted = new LerpFloatLayer(
            adjustGroundwater(level, chunkX, chunkZ, base.value00()),
            adjustGroundwater(level, chunkX, chunkZ + 15, base.value01()),
            adjustGroundwater(level, chunkX + 15, chunkZ, base.value10()),
            adjustGroundwater(level, chunkX + 15, chunkZ + 15, base.value11()));
        final float u = (x & 15) / 16f, v = (z & 15) / 16f;
        return Math.min(500f, environment.rainfall().getValue(u, v) + adjusted.getValue(u, v));
    }

    private static float adjustGroundwater(WorldGenLevel level, int x, int z, float water)
    {
        final int height = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
        return water * Mth.clampedMap(height, BiomeNoise.SEA_LEVEL_Y + 10, BiomeNoise.SEA_LEVEL_Y + 25, 1f, 0f);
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
        DynamicRegistries.register(GeologySettings.ROCK_KEY, GeologySettings.Rock.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> warnLegacyWorldgen(server.getResourceManager()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> GeologyRegion.clear());
        Registry.register(BuiltInRegistries.CHUNK_GENERATOR, LFC.id("overworld"), TFCChunkGenerator.CODEC);
        Registry.register(BuiltInRegistries.BIOME_SOURCE, LFC.id("overworld"), RegionBiomeSource.CODEC);
        Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("geology"), CODEC);
        GeologyDeposit.register();
        GeologyVeinFeature.register();
        GeologyLooseRock.register();
        GeologyGroundcover.register();
        VolcanicEasingPlacement.register();
    }

    private static void warnLegacyWorldgen(net.minecraft.server.packs.resources.ResourceManager resources)
    {
        for (String old : List.of("worldgen/configured_feature", "worldgen/configured_carver",
            "tags/worldgen/configured_feature", "tags/worldgen/configured_carver"))
        {
            final var entries = resources.listResources(old, id -> id.getPath().endsWith(".json"));
            if (!entries.isEmpty())
            {
                final var packs = entries.values().stream().map(resource -> resource.sourcePackId()).distinct().sorted().toList();
                LFC.LOGGER.warn("Ignored {} legacy {} files in {}. Convert the original TFC data pack with fabric/scripts/world_entries.py before generating new chunks.", entries.size(), old, packs);
            }
        }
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
        final GeologyRegion region = region(level);
        final GeologyLayers layers = region.layers;
        final GeologyLayers.Rock[] surface = layers.surface(region, chunk, x, z);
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
                    final GeologyLayers.Rock below = layers.hostRock(chunk.getBlockState(cursor.below()).getBlock());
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
        final BlockState state = mossy && rock.mossy() != null ? rock.mossy() : rock.loose();
        if (state != null && state.hasProperty(StoneLoose.COUNT))
        {
            placeOnGround(level, pos, state.setValue(StoneLoose.COUNT, 1 + random.nextInt(2)));
        }
    }

    static void placeOnGround(WorldGenLevel level, BlockPos pos, BlockState state)
    {
        final BlockState existing = level.getBlockState(pos);
        if (existing.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock &&
            state.hasProperty(StoneGroundFluid.FLUID) && StoneGroundFluid.canContain(existing.getFluidState()))
        {
            state = StoneGroundFluid.fillForPlacement(state, existing.getFluidState());
        }
        else if (existing.is(Blocks.WATER) && existing.getFluidState().isSource() && state.hasProperty(BlockStateProperties.WATERLOGGED))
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
