/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.material.MapColor;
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
    private record Patch(String block, int chance, int tries, int spread, int ySpread, boolean dynamic, boolean heightmap, boolean inSquare, ClimatePlacement climate, boolean fuzzy) {}

    record Disc(int min, int max, int height, float integrity, int chance, int water, ClimatePlacement climate, boolean fuzzy)
    {
        int getRadius(RandomSource random) { return max > min ? min + random.nextInt(max - min) : min; }
        int getHeight() { return height; }
        BlockState getState(BlockState state)
        {
            return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) ? Blocks.CLAY.defaultBlockState() : null;
        }
    }

    record Climate(float temperature, float groundwater, float rainfall, float variance, int y, ForestType type)
    {
        boolean allows(ClimatePlacement c, boolean fuzzy, RandomSource random)
        {
            final float water = c.ignoresRivers() ? rainfall : groundwater;
            final float rain = c.isRainVarianceAbsolute() ? Math.abs(variance) : variance;
            final boolean valid = temperature >= c.getMinTemp() && temperature <= c.getMaxTemp()
                && water >= c.getMinGroundwater() && water <= c.getMaxGroundwater()
                && rain >= c.getMinRainVariance() && rain <= c.getMaxRainVariance()
                && y >= c.getMinElevation() && y <= c.getMaxElevation()
                && type.getDensity() >= c.getMinForest() && type.getDensity() <= c.getMaxForest()
                && (c.getTypes().isEmpty() || c.getTypes().contains(type));
            if (!valid || !fuzzy) return valid;
            final float t = Math.abs(temperature - (c.getMinTemp() + c.getMaxTemp()) / 2f) / (c.getMaxTemp() - c.getMinTemp());
            final float w = Math.abs(water - (c.getMinGroundwater() + c.getMaxGroundwater()) / 2f) / (c.getMaxGroundwater() - c.getMinGroundwater());
            final float r = Math.abs(rain - (c.getMinRainVariance() + c.getMaxRainVariance()) / 2f) / (c.getMaxRainVariance() - c.getMinRainVariance());
            return random.nextFloat() * random.nextFloat() > Math.max(t, Math.max(w, r));
        }
    }

    static ClimatePlacement climate(JsonObject node)
    {
        return ClimatePlacement.CODEC.codec().parse(JsonOps.INSTANCE, node.get("climate")).getOrThrow();
    }

    private static boolean fuzzy(JsonObject node)
    {
        final JsonObject climate = node.getAsJsonObject("climate");
        return climate.has("fuzzy") && climate.get("fuzzy").getAsBoolean();
    }

    static void register()
    {
        final JsonObject data = Geology.template("vegetation");
        Wood.register(data.getAsJsonArray("wood").asList().stream().map(e -> e.getAsString()).toList());
        MarineVegetation.register();
        CaveMask.register();
        CaveFeatures.register();
        SurfaceFeatures.register();
        data.getAsJsonObject("krummholz").entrySet().forEach(entry -> {
            final String block = entry.getValue().getAsJsonObject().get("block").getAsString().substring(4);
            FlammableBlockRegistry.getDefaultInstance().add(LFC.block(block, Krummholz::new), 5, 5);
        });
        LFC.block("tree_roots", p -> new TreeRoots(p.randomTicks().mapColor(MapColor.PODZOL).strength(0.7f)
            .sound(BlockSoundSets.MANGROVE_ROOTS).noOcclusion().ignitedByLava()));
        for (String soil : List.of("entisol", "aridisol", "oxisol", "fluvisol", "andisol", "podzol", "alfisol", "mollisol"))
        {
            LFC.block("rooted_dirt/" + soil, p -> new SoilDirt.Rooted(p.mapColor(MapColor.DIRT)
                .strength(2f).sound(BlockSoundSets.ROOTED_DIRT), soil));
            LFC.block("muddy_roots/" + soil, p -> new RotatedPillarBlock(p.mapColor(MapColor.DIRT)
                .strength(4f).sound(BlockSoundSets.MUDDY_MANGROVE_ROOTS)));
        }
        data.getAsJsonObject("terrestrial").entrySet().forEach(entry -> {
            final String path = entry.getKey(), kind = entry.getValue().getAsString();
            final var block = switch (kind)
            {
                case "SHORT_GRASS" -> LFC.block(path, p -> new WildPlant.Grass(xz(p)));
                case "BEACH_GRASS" -> LFC.block(path, p -> new WildPlant.BeachGrass(xz(p)));
                case "TALL_GRASS" -> LFC.block(path, p -> new WildPlant.TallGrass(xz(p)));
                case "FLOWERBED" -> LFC.block(path, WildPlant.Flowerbed::new);
                case "CREEPING" -> LFC.block(path, WildPlant.Creeping::new);
                case "CREEPING_STONE" -> LFC.block(path, p -> new WildPlant.Creeping(p, true));
                case "TALL_SHRUB" -> LFC.block(path, PlantExtras.TallShrub::new);
                case "SHRUB", "SHORT_SHRUB" -> LFC.block(path, PlantExtras.Shrub::new);
                case "CACTUS" -> LFC.block(path, p -> new PlantExtras.Cactus(p, true));
                case "PASSABLE_CACTUS" -> LFC.block(path, p -> new PlantExtras.Cactus(p, false));
                case "CACTUSBED" -> LFC.block(path, PlantExtras.CactusBed::new);
                case "EPIPHYTE" -> LFC.block(path, PlantExtras.WallPlant::new);
                case "PERCHED_EPIPHYTE" -> LFC.block(path, p -> new PlantExtras.Perched(xz(p)));
                case "TWISTING_SOLID_TOP" -> LFC.block(path, p -> new PlantColumns.Head(p, path.substring(6), true, 2, 5));
                case "TWISTING_SOLID" -> LFC.blockOnly(path, p -> new PlantColumns.Body(p, path.substring(6).replaceFirst("_plant$", ""), true));
                case "TWISTING_TOP", "TWISTING_TOP_SHORT" -> LFC.block(path, p -> new PlantColumns.Head(p, path.substring(6), false, kind.equals("TWISTING_TOP") ? 4 : 2, kind.equals("TWISTING_TOP") ? 8 : 4));
                case "TWISTING" -> LFC.blockOnly(path, p -> new PlantColumns.Body(p, path.substring(6).replaceFirst("_plant$", ""), false));
                case "BRANCHING_CACTUS" -> LFC.blockOnly(path, Saguaro.Body::new);
                case "BRANCHING_CACTUS_TOP" -> LFC.block(path, Saguaro.Head::new);
                case "CACTUS_FLOWER" -> LFC.block(path, Saguaro.Fruit::new);
                case "BAMBOO" -> LFC.block(path, PlantBamboo.Stalk::new);
                case "BAMBOO_SAPLING" -> LFC.blockOnly(path, PlantBamboo.Sapling::new);
                case "VINE" -> LFC.block(path, PlantVines::new);
                case "WEEPING_TOP" -> LFC.block(path, p -> new PlantExtras.VineHead(p, path.substring(6)));
                case "WEEPING" -> LFC.blockOnly(path, p -> new PlantExtras.VineBody(p, path.substring(6).replaceFirst("_plant$", "")));
                case "DRY", "DEAD_BUSH" -> LFC.block(path, p -> new WildPlant.Dry(xz(p)));
                default -> LFC.block(path, p -> new WildPlant(xz(p).replaceable(), null));
            };
            // Golden bamboo copies vanilla's properties in TFC and does not catch fire itself.
            if (!kind.startsWith("BAMBOO")) FlammableBlockRegistry.getDefaultInstance().add(block, 30, 60);
            if (kind.endsWith("CACTUS") || kind.equals("BRANCHING_CACTUS_TOP"))
                net.fabricmc.fabric.api.registry.LandPathTypeRegistry.register(block, net.minecraft.world.level.pathfinder.PathType.DAMAGING, null);
        });
        PlantPots.register();
        ForestTrees.load(data);
        VegetationPass.load(data);
        for (String item : List.of("alfalfa", "canola", "jute", "papyrus")) LFC.item(item, Item::new);
        data.getAsJsonObject("patches").entrySet().forEach(group -> {
            final List<Patch> patches = group.getValue().getAsJsonArray().asList().stream().map(e -> {
                final JsonObject node = e.getAsJsonObject();
                final String path = node.get("block").getAsString();
                if (path.equals("plant/water_canna"))
                {
                    final var waterCanna = LFC.blockOnly(path, WildPlant.FloatingFresh::new);
                    LFC.item(path, p -> new net.minecraft.world.item.PlaceOnFluidBlockItem(waterCanna, p.useBlockDescriptionPrefix()));
                }
                if (path.startsWith("wild_crop/") && group.getKey().equals("wild_crops"))
                    FlammableBlockRegistry.getDefaultInstance().add(LFC.block(path), 30, 60);
                return new Patch(path, node.get("chance").getAsInt(), node.get("tries").getAsInt(),
                    node.get("spread").getAsInt(), node.get("y_spread").getAsInt(), node.get("dynamic").getAsBoolean(),
                    node.get("heightmap").getAsBoolean(), node.get("in_square").getAsBoolean(), climate(node), fuzzy(node));
            }).toList();
            PATCHES.put(group.getKey(), patches);
        });
        data.getAsJsonObject("discs").entrySet().forEach(entry -> {
            final JsonObject node = entry.getValue().getAsJsonObject();
            DISCS.put(entry.getKey(), new Disc(node.get("min").getAsInt(), node.get("max").getAsInt(), node.get("height").getAsInt(),
                node.get("integrity").getAsFloat(), node.get("chance").getAsInt(), node.get("water").getAsInt(), climate(node), fuzzy(node)));
        });
        Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("vegetation"), CODEC);
    }

    /** TFC shifts these plants sideways a little so that they do not stand in a grid. */
    static net.minecraft.world.level.block.state.BlockBehaviour.Properties xz(net.minecraft.world.level.block.state.BlockBehaviour.Properties p)
    { return p.offsetType(net.minecraft.world.level.block.state.BlockBehaviour.OffsetType.XZ); }
    @Override public MapCodec<Vegetation> codec() { return CODEC; }

    static final class Site
    {
        final int x, z, seaLevel;
        final BlockPos origin;
        final WorldGenLevel level;
        final GeologyRegion region;
        final RegionEnvironment env;
        final LerpFloatLayer water;

        Site(WorldGenLevel level, BlockPos origin, int seaLevel)
        {
            this.level = level;
            this.origin = origin;
            this.seaLevel = seaLevel;
            x = origin.getX() & ~15;
            z = origin.getZ() & ~15;
            region = Geology.region(level);
            final RegionEnvironment generated = region.environment(x, z);
            final LegacyClimate legacy = LegacyClimate.loaded(level, x, z);
            final var saved = legacy == null ? GeneratedChunkData.loaded(level, x, z, generated) : java.util.Optional.<RegionEnvironment>empty();
            env = legacy != null ? legacy.environment(generated) : saved.orElse(generated);
            final LerpFloatLayer base = env.baseGroundwater();
            water = legacy != null || saved.isPresent() ? base : new LerpFloatLayer(water(0, 0, base.value00()), water(0, 15, base.value01()),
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
            final float scale = region.settings == null ? GeologyRegion.SETTINGS.get("temperature_scale").getAsFloat() : region.settings.temperatureScale();
            final boolean north = ForestPlacement.getInNorthernHemisphere(pos.getZ(), scale);
            return new Climate(temp, humidity, env.rainfall().getValue(u, v), (north ? 1 : -1) * env.rainfallVariance().getValue(u, v), y, env.forestType());
        }

        BlockPos sample(RandomSource random)
        {
            return sample(random, Heightmap.Types.OCEAN_FLOOR_WG);
        }

        BlockPos sample(RandomSource random, Heightmap.Types heightmap)
        {
            final int px = x + random.nextInt(16), pz = z + random.nextInt(16);
            return new BlockPos(px, level.getHeight(heightmap, px, pz), pz);
        }

        BlockPos surface(int px, int pz)
        {
            return new BlockPos(px, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, px, pz), pz);
        }

        BlockPos worldSurface(int px, int pz)
        {
            return new BlockPos(px, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, px, pz), pz);
        }

        int patchTries(Patch patch, BlockPos pos)
        {
            int tries = patch.tries;
            if (!patch.dynamic) return tries;
            if (pos.getY() > seaLevel + 25)
                tries *= 1f - Mth.clampedMap(pos.getY(), seaLevel + 25, seaLevel + 100, 0f, 0.8f);
            return switch (env.forestType().getDensity())
            {
                case 4 -> Math.min(tries, 8);
                case 3 -> Math.min(tries, 14);
                case 2 -> Math.min(tries, 40);
                default -> (int) (tries * ((region.settings == null
                    ? GeologyRegion.SETTINGS.get("grass_density").getAsFloat() : region.settings.grassDensity()) * 2f));
            };
        }
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin)
    {
        if (!(generator instanceof TFCChunkGenerator)) return false;
        final Disc disc = DISCS.get(group);
        if (disc != null && random.nextFloat() >= 1f / disc.chance) return false;
        final Site site = new Site(level, origin, generator.getSeaLevel());
        if (disc != null)
        {
            final BlockPos pos = site.sample(random, Heightmap.Types.WORLD_SURFACE_WG);
            if (!site.at(pos).allows(disc.climate, disc.fuzzy, random)) return false;
            if (disc.water > 0)
            {
                // The original looks for minecraft:water at this height and as far below as the radius.
                boolean wet = false;
                for (BlockPos near : BlockPos.betweenClosed(pos.offset(-disc.water, -disc.water, -disc.water), pos.offset(disc.water, 0, disc.water)))
                {
                    if (level.getFluidState(near).getType() == net.minecraft.world.level.material.Fluids.WATER) { wet = true; break; }
                }
                if (!wet) return false;
            }
            if (!ForestPlacement.placeDisc(level, pos, random, disc)) return false;
            placePatches(PATCHES.get("clay_indicators"), site, pos, random, Integer.MAX_VALUE);
            return true;
        }
        if (VegetationPass.has(group)) return VegetationPass.place(group, site, random);
        final List<Patch> patches = PATCHES.get(group);
        if (patches == null) return ForestTrees.place(group, site, random);
        if (group.equals("surface_grasses"))
        {
            final List<Patch> rotated = new ArrayList<>(patches);
            final float u = (origin.getX() & 15) / 16f, v = (origin.getZ() & 15) / 16f;
            final int rotation = (int) Math.ceil(site.env.temperature().getValue(u, v) * 10 * rotated.size());
            Collections.rotate(rotated, rotation);
            return placePatches(rotated, site, null, random, 2);
        }
        return placePatches(patches, site, null, random, Integer.MAX_VALUE);
    }

    private static boolean placePatches(List<Patch> patches, Site site, BlockPos center, RandomSource random, int limit)
    {
        final WorldGenLevel level = site.level;
        boolean placed = false;
        int successful = 0;
        for (Patch patch : patches)
        {
            if (patch.chance > 1 && random.nextFloat() >= 1f / patch.chance) continue;
            BlockPos pos = center == null ? site.origin : center;
            if (patch.inSquare) pos = pos.offset(random.nextInt(16), 0, random.nextInt(16));
            if (patch.heightmap) pos = site.worldSurface(pos.getX(), pos.getZ());
            if (!site.at(pos).allows(patch.climate, patch.fuzzy, random)) continue;
            final BlockState state = LFC.block(patch.block).defaultBlockState();
            final boolean tall = state.hasProperty(WildPlant.TallCrop.PART);
            final boolean tallPlant = state.hasProperty(WildPlant.TallGrass.PART);
            final boolean cactus = state.getBlock() instanceof PlantExtras.Cactus;
            final boolean rice = state.getBlock() instanceof CropWildRice;
            final boolean aquatic = patch.block.equals("plant/water_canna");
            final int spread = patch.spread + 1, ySpread = patch.ySpread + 1;
            final int tries = site.patchTries(patch, pos);
            boolean patchPlaced = false;
            for (int i = 0; i < tries; ++i)
            {
                final int dx = random.nextInt(spread) - random.nextInt(spread);
                random.nextInt(ySpread);
                random.nextInt(ySpread);
                final int dz = random.nextInt(spread) - random.nextInt(spread);
                BlockPos at = rice ? site.surface(pos.getX() + dx, pos.getZ() + dz)
                    : site.worldSurface(pos.getX() + dx, pos.getZ() + dz);
                if (rice && (level.getFluidState(at.below()).is(FluidTags.WATER) || random.nextFloat() <= 0f)) continue;
                final var fluid = level.getFluidState(at);
                final boolean wetRice = rice && CropFreshWater.fresh(fluid);
                if (!level.isInsideBuildHeight(at.getY()) || (!level.isEmptyBlock(at) && !wetRice) || !state.canSurvive(level, at)) continue;
                if (aquatic && !VegetationWater.shallow(level, at, random, 0, 5)) continue;
                BlockState plant = state.hasProperty(BlockStateProperties.AGE_3)
                    ? state.setValue(BlockStateProperties.AGE_3, aquatic ? 1 : tallPlant ? 1 + random.nextInt(3) : random.nextInt(4)) : state;
                if (wetRice) plant = plant.setValue(CropState.FLUID, CropState.Fluid.WATER);
                if (plant.getBlock() instanceof WildPlant.SpreadingCrop crop)
                {
                    final Direction direction = Direction.Plane.HORIZONTAL.getRandomDirection(random);
                    final BlockPos fruitPos = at.relative(direction);
                    if (!level.isInsideBuildHeight(fruitPos.getY()) || !level.isEmptyBlock(fruitPos)
                        || !level.getBlockState(fruitPos.below()).is(net.minecraft.tags.BlockTags.DIRT)) continue;
                    final BlockState fruit = crop.fruit().defaultBlockState();
                    if (!level.setBlock(fruitPos, fruit, 2)) continue;
                    crop.fruit().setPlacedBy(level.getLevel(), fruitPos, fruit, null, new net.minecraft.world.item.ItemStack(crop.fruit()));
                    plant = crop.connect(plant, direction);
                }
                if (level.setBlock(at, plant, 2))
                {
                    if (tall) level.setBlock(at.above(), plant.setValue(WildPlant.TallCrop.PART, WildCropSeason.Part.TOP), 2);
                    if (tallPlant) level.setBlock(at.above(), plant.setValue(WildPlant.TallGrass.PART, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
                    if (cactus && !tallPlant) level.setBlock(at.above(), plant.setValue(PlantExtras.Cactus.PART, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
                    placed = patchPlaced = true;
                }
            }
            if (patchPlaced && ++successful >= limit) break;
        }
        return placed;
    }
}
