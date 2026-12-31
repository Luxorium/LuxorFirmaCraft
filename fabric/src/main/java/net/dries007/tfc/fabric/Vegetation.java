/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.dries007.tfc.fabric.world.chunkdata.ForestType;
import net.dries007.tfc.fabric.world.chunkdata.LerpFloatLayer;
import net.dries007.tfc.fabric.world.chunkdata.RegionEnvironment;
import net.dries007.tfc.fabric.world.placement.ClimatePlacement;

record Vegetation(String group) implements Feature
{
    private static final MapCodec<Vegetation> CODEC = Codec.STRING.fieldOf("group").xmap(Vegetation::new, Vegetation::group);
    private static final Map<String, List<Patch>> PATCHES = new LinkedHashMap<>();
    private static final Map<String, Disc> DISCS = new LinkedHashMap<>();
    private record Patch(String block, int chance, int tries, int spread, ClimatePlacement climate) {}

    record Disc(int min, int max, int height, float integrity, int chance, int water, ClimatePlacement climate)
    {
        int getRadius(RandomSource random) { return max > min ? min + random.nextInt(max - min) : min; }
        int getHeight() { return height; }
        BlockState getState(BlockState state)
        {
            return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) ? Blocks.CLAY.defaultBlockState() : null;
        }
    }

    record Climate(float temperature, float groundwater, float variance, int y, ForestType type)
    {
        boolean allows(ClimatePlacement c)
        {
            final float rain = c.isRainVarianceAbsolute() ? Math.abs(variance) : variance;
            return temperature >= c.getMinTemp() && temperature <= c.getMaxTemp()
                && groundwater >= c.getMinGroundwater() && groundwater <= c.getMaxGroundwater()
                && rain >= c.getMinRainVariance() && rain <= c.getMaxRainVariance()
                && y >= c.getMinElevation() && y <= c.getMaxElevation()
                && type.getDensity() >= c.getMinForest() && type.getDensity() <= c.getMaxForest()
                && (c.getTypes().isEmpty() || c.getTypes().contains(type));
        }
    }

    static ClimatePlacement climate(JsonObject node)
    {
        return ClimatePlacement.CODEC.codec().parse(JsonOps.INSTANCE, node.get("climate")).getOrThrow();
    }

    static void register()
    {
        final JsonObject data = Geology.template("vegetation");
        Wood.register(data.getAsJsonArray("wood").asList().stream().map(e -> e.getAsString()).toList());
        ForestTrees.load(data);
        LFC.blockOnly("groundcover/stick", WildPlant.Twig::new);
        for (String item : List.of("alfalfa", "canola", "jute", "papyrus")) LFC.item(item, Item::new);
        data.getAsJsonObject("patches").entrySet().forEach(group -> {
            final List<Patch> patches = group.getValue().getAsJsonArray().asList().stream().map(e -> {
                final JsonObject node = e.getAsJsonObject();
                final String path = node.get("block").getAsString();
                if (path.startsWith("wild_crop/"))
                {
                    if (node.get("tall").getAsBoolean()) LFC.blockOnly(path, WildPlant.TallCrop::new);
                    else LFC.blockOnly(path, WildPlant.Crop::new);
                    LFC.item("seeds/" + path.substring(10), Item::new);
                }
                else if (group.getKey().equals("clay_indicators"))
                {
                    if (path.equals("plant/pampas_grass")) LFC.block(path, WildPlant.PampasGrass::new);
                    else LFC.block(path, p -> new WildPlant.Indicator(p, path.equals("plant/water_canna")));
                }
                else if (path.startsWith("plant/")) LFC.block(path, WildPlant.Grass::new);
                return new Patch(path, node.get("chance").getAsInt(), node.get("tries").getAsInt(),
                    node.get("spread").getAsInt(), climate(node));
            }).toList();
            PATCHES.put(group.getKey(), patches);
        });
        data.getAsJsonObject("discs").entrySet().forEach(entry -> {
            final JsonObject node = entry.getValue().getAsJsonObject();
            DISCS.put(entry.getKey(), new Disc(node.get("min").getAsInt(), node.get("max").getAsInt(), node.get("height").getAsInt(),
                node.get("integrity").getAsFloat(), node.get("chance").getAsInt(), node.get("water").getAsInt(), climate(node)));
        });
        Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("vegetation"), CODEC);
    }

    @Override public MapCodec<Vegetation> codec() { return CODEC; }

    static final class Site
    {
        final int x, z;
        final WorldGenLevel level;
        final RegionEnvironment env;
        final LerpFloatLayer water;

        Site(WorldGenLevel level, BlockPos origin)
        {
            this.level = level;
            x = origin.getX() & ~15;
            z = origin.getZ() & ~15;
            env = GeologyRegion.get(level.getSeed()).environment(x, z);
            final LerpFloatLayer base = env.baseGroundwater();
            water = new LerpFloatLayer(water(0, 0, base.value00()), water(0, 15, base.value01()),
                water(15, 0, base.value10()), water(15, 15, base.value11()));
        }

        private float water(int dx, int dz, float base)
        {
            return ForestPlacement.modifyBaseGroundwaterPoint(level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x + dx, z + dz) - 1, base);
        }

        Climate at(BlockPos pos)
        {
            final float u = (pos.getX() & 15) / 16f, v = (pos.getZ() & 15) / 16f;
            final int y = pos.getY();
            final float temp = env.temperature().getValue(u, v) - Math.clamp((y - BiomeNoise.SEA_LEVEL_Y) * 0.16225f, 0, 17.822f);
            final float humidity = Math.min(500, env.rainfall().getValue(u, v) + water.getValue(u, v));
            final boolean north = ForestPlacement.getInNorthernHemisphere(pos.getZ(), GeologyRegion.SETTINGS.get("temperature_scale").getAsFloat());
            return new Climate(temp, humidity, (north ? 1 : -1) * env.rainfallVariance().getValue(u, v), y, env.forestType());
        }

        BlockPos sample(RandomSource random)
        {
            return surface(x + random.nextInt(16), z + random.nextInt(16));
        }

        BlockPos surface(int px, int pz)
        {
            return new BlockPos(px, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, px, pz), pz);
        }
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin)
    {
        if (!(generator instanceof TFCChunkGenerator)) return false;
        final Disc disc = DISCS.get(group);
        if (disc != null && random.nextInt(disc.chance) != 0) return false;
        final Site site = new Site(level, origin);
        if (disc != null)
        {
            final BlockPos pos = site.sample(random);
            if (!site.at(pos).allows(disc.climate)) return false;
            if (disc.water > 0)
            {
                boolean wet = false;
                for (BlockPos near : BlockPos.betweenClosed(pos.offset(-disc.water, -1, -disc.water), pos.offset(disc.water, 0, disc.water)))
                {
                    if (level.getFluidState(near).is(FluidTags.WATER)) { wet = true; break; }
                }
                if (!wet) return false;
            }
            if (!ForestPlacement.placeDisc(level, pos, random, disc)) return false;
            placePatches(PATCHES.get("clay_indicators"), site, pos, random);
            return true;
        }
        final List<Patch> patches = PATCHES.get(group);
        if (patches == null) return ForestTrees.place(group, site, random);
        return placePatches(patches, site, null, random);
    }

    private static boolean placePatches(List<Patch> patches, Site site, BlockPos center, RandomSource random)
    {
        final WorldGenLevel level = site.level;
        boolean placed = false;
        for (Patch patch : patches)
        {
            if (random.nextInt(patch.chance) != 0) continue;
            final BlockPos pos = center == null ? site.sample(random) : center;
            if (!site.at(pos).allows(patch.climate)) continue;
            final BlockState state = LFC.block(patch.block).defaultBlockState();
            final CalendarDate date = state.hasProperty(WildPlant.Crop.MATURE) ? CalendarSystem.now(level.getLevel()) : null;
            final boolean tall = state.hasProperty(WildPlant.TallCrop.PART);
            final boolean pampas = state.getBlock() instanceof WildPlant.PampasGrass;
            final boolean aquatic = patch.block.equals("plant/water_canna");
            final int spread = patch.spread + 1;
            for (int i = 0; i < patch.tries; ++i)
            {
                BlockPos at = site.surface(pos.getX() + random.nextInt(spread) - random.nextInt(spread),
                    pos.getZ() + random.nextInt(spread) - random.nextInt(spread));
                if (aquatic)
                {
                    final int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, at.getX(), at.getZ());
                    if (y <= at.getY() || y > at.getY() + 5) continue;
                    at = at.atY(y);
                }
                if (!level.isInsideBuildHeight(at.getY()) || !level.isEmptyBlock(at) || !state.canSurvive(level, at)) continue;
                BlockState plant = state.hasProperty(BlockStateProperties.AGE_3)
                    ? state.setValue(BlockStateProperties.AGE_3, random.nextInt(4)) : state;
                if (date != null) plant = plant.setValue(WildPlant.Crop.MATURE, WildCropSeason.isMature(date, at));
                if ((pampas || tall) && (!level.isInsideBuildHeight(at.getY() + 1) || !level.isEmptyBlock(at.above()))) continue;
                if (pampas)
                {
                    DoublePlantBlock.placeAt(level, plant, at, 2);
                    placed = true;
                }
                else if (level.setBlock(at, plant, 2))
                {
                    if (tall) level.setBlock(at.above(), plant.setValue(WildPlant.TallCrop.PART, WildCropSeason.Part.TOP), 2);
                    placed = true;
                }
            }
        }
        return placed;
    }
}
