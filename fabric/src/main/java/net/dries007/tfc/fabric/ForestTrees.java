/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockRotProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.levelgen.Heightmap;

import net.dries007.tfc.fabric.ForestPlacement.Entry;
import net.dries007.tfc.fabric.Vegetation.Climate;
import net.dries007.tfc.fabric.Vegetation.Site;
import net.dries007.tfc.fabric.world.chunkdata.ForestType;
import net.dries007.tfc.fabric.world.noise.OpenSimplex2D;

final class ForestTrees
{
    private static final Map<String, JsonObject> TREES = new LinkedHashMap<>();
    private static final Map<String, JsonObject> KRUMMHOLZ = new LinkedHashMap<>();
    private static final Map<String, JsonObject> FOREST_SOILS = new LinkedHashMap<>();
    private static final OpenSimplex2D SOIL_NOISE = new OpenSimplex2D(913703L);
    private static final TagKey<net.minecraft.world.level.block.Block> BUSH_GROUND = TagKey.create(Registries.BLOCK, LFC.id("bush_plantable_on"));
    private static final TagKey<net.minecraft.world.level.block.Block> SEA_BUSH_GROUND = TagKey.create(Registries.BLOCK, LFC.id("sea_bush_plantable_on"));
    private static final TagKey<net.minecraft.world.level.block.Block> TREE_GROUND = TagKey.create(Registries.BLOCK, LFC.id("tree_grows_on"));
    private static final TagKey<net.minecraft.world.level.block.Block> SINGLE_BLOCK_REPLACEABLE = TagKey.create(Registries.BLOCK, LFC.id("single_block_replaceable"));
    private static final TagKey<net.minecraft.world.level.block.Block> STONES = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "stones"));
    private static final TagKey<net.minecraft.world.level.block.Block> GRAVELS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "gravels"));
    private static final TagKey<net.minecraft.world.level.material.Fluid> ANY_INFINITE_WATER = TagKey.create(Registries.FLUID, LFC.id("any_infinite_water"));
    private static final Map<String, List<Entry>> FORESTS = new LinkedHashMap<>();
    private static final Map<Entry, JsonObject> ENTRY_DATA = new IdentityHashMap<>();

    static void load(JsonObject data)
    {
        data.getAsJsonObject("trees").entrySet().forEach(tree -> TREES.put(tree.getKey(), tree.getValue().getAsJsonObject()));
        data.getAsJsonObject("krummholz").entrySet().forEach(tree -> KRUMMHOLZ.put(tree.getKey(), tree.getValue().getAsJsonObject()));
        data.getAsJsonObject("forest_soils").entrySet().forEach(soil -> FOREST_SOILS.put(soil.getKey(), soil.getValue().getAsJsonObject()));
        data.getAsJsonObject("forests").entrySet().forEach(forest -> {
            FORESTS.put(forest.getKey(), forest.getValue().getAsJsonArray().asList().stream().map(element -> {
                final JsonObject entry = element.getAsJsonObject();
                final String normal = entry.get("normal_tree").getAsString();
                final Entry result = new Entry(Vegetation.climate(entry), normal, entry.get("dead_tree").getAsString(),
                    entry.has("old_growth_tree") ? entry.get("old_growth_tree").getAsString() : normal,
                    chance(entry, "old_growth_chance", 6), chance(entry, "spoiler_old_growth_chance", 200),
                    chance(entry, "dead_chance", 75), chance(entry, "fallen_tree_chance", 14));
                ENTRY_DATA.put(result, entry);
                return result;
            }).toList());
        });
    }

    private static int chance(JsonObject entry, String key, int fallback)
    {
        return entry.has(key) ? entry.get(key).getAsInt() : fallback;
    }

    private static Entry select(List<Entry> entries, Climate c, RandomSource random)
    {
        final List<Entry> valid = new ArrayList<>();
        for (Entry entry : entries)
        {
            if (entry.isValid(c.temperature(), c.groundwater(), c.variance(), c.y())) valid.add(entry);
        }
        valid.sort(Comparator.comparingDouble(e -> e.distanceFromMean(c.temperature(), c.groundwater(), c.variance(), c.y())));
        return ForestPlacement.choose(valid, c.type(), random);
    }

    static boolean place(String group, Site site, RandomSource random)
    {
        final List<Entry> entries = FORESTS.get(group);
        final ForestType type = site.env.forestType();
        if (entries == null) return false;
        placeForestSoils(entries, site);
        if (random.nextFloat() > type.getPerChunkChance()) return false;
        final int count = type.sampleTrees(random);
        final int bushes = type.sampleBushes(random);
        boolean placedTrees = false;
        boolean placed = false;
        for (int i = 0; i < count; i++)
        {
            BlockPos pos = site.sample(random);
            final Entry entry = select(entries, site.at(pos), random);
            if (entry == null) continue;
            final JsonObject entryData = ENTRY_DATA.get(entry);
            if (entryData.has("floating") && entryData.get("floating").getAsBoolean())
            {
                if (pos.getY() < net.dries007.tfc.fabric.world.biome.BiomeNoise.SEA_LEVEL_Y - 4) continue;
                pos = pos.atY(site.level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, pos.getX(), pos.getZ()) + random.nextInt(2));
            }
            final String key;
            final float temperature = site.at(pos).temperature();
            final float minTemp = entry.climate().getMinTemp();
            final float krumChance = temperature > minTemp + 5f ? 0f : Mth.clampedMap(temperature, minTemp + 2.5f, minTemp + 5f, 1f, 0f);
            if (entryData.has("krummholz") && random.nextFloat() < krumChance) key = entryData.get("krummholz").getAsString();
            else if (type.isPrimary() && entry.oldGrowthChance() > 0 && random.nextInt(entry.oldGrowthChance()) == 0) key = entry.old();
            else if (entry.deadChance() > 0 && (random.nextInt(entry.deadChance()) == 0 || type.isDead())) key = entry.dead();
            else if (entry.spoilerOldGrowthChance() > 0 && random.nextInt(entry.spoilerOldGrowthChance()) == 0) key = entry.old();
            else key = entry.normal();
            placedTrees |= KRUMMHOLZ.containsKey(key) ? placeKrummholz(site.level, pos, random, KRUMMHOLZ.get(key))
                : placeTree(site.level, pos, random, TREES.get(key));
        }

        for (int i = 0; i < bushes; ++i)
        {
            final BlockPos pos = site.sample(random, Heightmap.Types.WORLD_SURFACE_WG);
            final Entry entry = select(entries, site.at(pos), random);
            final BlockState at = site.level.getBlockState(pos);
            final BlockState below = site.level.getBlockState(pos.below());
            if (entry == null || !at.getFluidState().isEmpty() || !worldgenReplaceable(at) || !below.is(BUSH_GROUND)) continue;
            final JsonObject data = ENTRY_DATA.get(entry);
            if (data.has("bush_log") && data.has("bush_leaves"))
            {
                final String logName = data.getAsJsonObject("bush_log").get("Name").getAsString().substring(4);
                final String leafName = data.get("bush_leaves").getAsString().substring(4);
                final BlockState log = LFC.block(logName).defaultBlockState()
                    .setValue(Wood.BRANCH, net.dries007.tfc.common.blocks.wood.BranchDirection.DOWN);
                final BlockState leaves = LFC.block(leafName).defaultBlockState();
                BlockPos bushPos = pos;
                placeBushPart(site.level, bushPos, log, leaves, 1f, random, true);
                for (int j = 0; j < 5; j++)
                {
                    if (random.nextInt(4) == 0)
                    {
                        bushPos = bushPos.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random));
                        placeBushPart(site.level, bushPos, leaves, leaves, .7f, random, false);
                        if (random.nextInt(6) == 0)
                        {
                            bushPos = bushPos.above();
                            placeBushPart(site.level, bushPos, leaves, leaves, .6f, random, false);
                            break;
                        }
                    }
                }
            }
            placed = true;
        }
        if (placedTrees)
        {
            placeGroundcover(entries, site, random, type.sampleGroundcover(random));
            placeLeafPiles(entries, site, random, type.sampleLeafPiles(random));
            placeFallenTree(entries, site, random);
        }
        return placedTrees || placed;
    }

    private static boolean replaceable(WorldGenLevel level, BlockPos pos)
    {
        return worldgenReplaceable(level.getBlockState(pos));
    }

    static boolean worldgenReplaceable(BlockState state)
    {
        return airOrEmptyFluid(state) || state.is(SINGLE_BLOCK_REPLACEABLE);
    }

    private static boolean airOrEmptyFluid(BlockState state)
    {
        return state.isAir() || state.getBlock() == state.getFluidState().getType().defaultFluidState().createLegacyBlock().getBlock();
    }

    private static void placeBushPart(WorldGenLevel level, BlockPos pos, BlockState center, BlockState leaves,
        float chance, RandomSource random, boolean needsEmptyCenter)
    {
        if (replaceable(level, pos)) level.setBlock(pos, center, 2);
        else if (needsEmptyCenter) return;
        for (Direction direction : Direction.values())
        {
            if (direction == Direction.DOWN) continue;
            final BlockPos at = pos.relative(direction);
            if (replaceable(level, at) && random.nextFloat() < chance) level.setBlock(at, leaves, 2);
        }
    }

    private static void placeGroundcover(List<Entry> entries, Site site, RandomSource random, int tries)
    {
        if (tries == 0) return;
        final BlockPos origin = site.sample(random, Heightmap.Types.OCEAN_FLOOR);
        final Entry entry = select(entries, site.at(origin), random);
        if (entry == null || !ENTRY_DATA.get(entry).has("groundcover")) return;
        final JsonArray choices = ENTRY_DATA.get(entry).getAsJsonArray("groundcover");
        for (int i = 0; i < tries; i++)
        {
            BlockState state = weightedState(choices, random);
            final BlockPos at = site.sample(random, Heightmap.Types.OCEAN_FLOOR);
            final var fluid = site.level.getFluidState(at);
            if (state.hasProperty(WoodWater.FLUID))
            {
                final WoodWater.Content content = WoodWater.of(fluid);
                if (!fluid.isEmpty() && content == WoodWater.Content.EMPTY) continue;
                state = state.setValue(WoodWater.FLUID, content);
            }
            else if (state.hasProperty(GroundFluidBlock.FLUID)) state = GroundFluidBlock.withPlacementFluid(state, fluid);
            else if (state.hasProperty(BlockStateProperties.WATERLOGGED))
            {
                if (fluid.isEmpty()) state = state.setValue(BlockStateProperties.WATERLOGGED, false);
                else if (fluid.getType() == net.minecraft.world.level.material.Fluids.WATER)
                    state = state.setValue(BlockStateProperties.WATERLOGGED, true);
                else continue;
            }
            else if (!fluid.isEmpty()) continue;
            if (state != null && replaceable(site.level, at)
                && site.level.getBlockState(at.below()).isFaceSturdy(site.level, at.below(), Direction.UP))
                site.level.setBlock(at, state, 2);
        }
    }

    private static void placeLeafPiles(List<Entry> entries, Site site, RandomSource random, int tries)
    {
        final BlockPos sample = site.sample(random, Heightmap.Types.OCEAN_FLOOR);
        final Entry entry = select(entries, site.at(sample), random);
        if (entry == null || !ENTRY_DATA.get(entry).has("fallen_leaves")) return;
        final BlockState leaves = LFC.block(ENTRY_DATA.get(entry).get("fallen_leaves").getAsString().substring(4)).defaultBlockState();
        for (int i = 0; i < tries; i++)
        {
            final BlockPos origin = site.sample(random, Heightmap.Types.OCEAN_FLOOR);
            for (int j = 0; j < 8; j++)
            {
                final BlockPos at = origin.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2);
                if (site.level.getFluidState(at).isEmpty() && replaceable(site.level, at)
                    && site.level.getBlockState(at.below()).isFaceSturdy(site.level, at.below(), Direction.UP))
                    site.level.setBlock(at, leaves.setValue(BlockStateProperties.LAYERS, random.nextInt(5) + 1), 3);
            }
        }
    }

    private static void placeForestSoils(List<Entry> entries, Site site)
    {
        final BlockPos origin = site.surface(site.x, site.z);
        final Climate climate = site.at(origin);
        final List<Entry> valid = new ArrayList<>();
        for (Entry entry : entries)
            if (entry.isValid(climate.temperature(), climate.groundwater(), climate.variance(), climate.y())) valid.add(entry);
        valid.sort(Comparator.comparingDouble(e -> e.distanceFromMean(climate.temperature(), climate.groundwater(), climate.variance(), climate.y())));
        while (valid.size() > site.env.forestType().getMaxTreeTypes()) valid.removeLast();
        int alternate = site.env.forestType().getAlternateSize();
        while (valid.size() > 1 && alternate-- > 0) valid.removeFirst();
        for (Entry entry : valid)
        {
            final JsonObject data = ENTRY_DATA.get(entry);
            if (data.has("soil_disc"))
            {
                final JsonObject config = FOREST_SOILS.get(data.get("soil_disc").getAsString());
                if (config != null) placeForestSoil(site, config);
            }
        }
    }

    private static int forestDensity(Site site, int x, int z)
    {
        final var generated = site.region.environment(x, z);
        final LegacyClimate legacy = LegacyClimate.loaded(site.level, x, z);
        return (legacy == null ? GeneratedChunkData.loaded(site.level, x, z, generated).orElse(generated) : legacy.environment(generated)).forestType().getDensity();
    }

    private static void placeForestSoil(Site site, JsonObject config)
    {
        final Map<net.minecraft.world.level.block.Block, BlockState> replacements = new IdentityHashMap<>();
        for (var element : config.getAsJsonArray("states"))
        {
            final JsonObject entry = element.getAsJsonObject();
            final var from = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(entry.get("replace").getAsString()));
            final var to = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(entry.get("with").getAsString()));
            if (from.isPresent() && to.isPresent()) replacements.put(from.get(), to.get().defaultBlockState());
        }
        if (replacements.isEmpty()) return;
        final double center = forestDensity(site, site.x, site.z);
        final double north = forestDensity(site, site.x, site.z - 16), south = forestDensity(site, site.x, site.z + 16);
        final double east = forestDensity(site, site.x + 16, site.z), west = forestDensity(site, site.x - 16, site.z);
        final double d00 = .25 * (center + west + north + forestDensity(site, site.x - 16, site.z - 16));
        final double d10 = .25 * (center + east + north + forestDensity(site, site.x + 16, site.z - 16));
        final double d01 = .25 * (center + west + south + forestDensity(site, site.x - 16, site.z + 16));
        final double d11 = .25 * (center + east + south + forestDensity(site, site.x + 16, site.z + 16));
        final int min = config.get("min_forest").getAsInt(), max = config.get("max_forest").getAsInt();
        final int height = config.get("height").getAsInt();
        final float spread = config.has("spread") ? config.get("spread").getAsFloat() : .05f;
        final float scale = config.has("noise_scale") ? config.get("noise_scale").getAsFloat() : 1f;
        final boolean inverted = config.has("inverted") && config.get("inverted").getAsBoolean();
        for (int dx = -3; dx <= 18; dx++)
        {
            final int cx = Math.clamp(dx, 0, 15);
            final double fx = smooth(cx / 15.0);
            for (int dz = -3; dz <= 18; dz++)
            {
                final int cz = Math.clamp(dz, 0, 15);
                final double fz = smooth(cz / 15.0);
                final int x = site.x + dx, z = site.z + dz;
                final double density = d00 + (d10 - d00) * fx + (d01 - d00) * fz + (d00 - d10 - d01 + d11) * fx * fz;
                double soil = Mth.clampedMap(density + SOIL_NOISE.noise(x * spread, z * spread) * scale, min - .25, max + .25, 0, 1);
                if (inverted) soil = 1 - soil;
                if (cx != dx || cz != dz)
                {
                    final double edge = .5 - Math.abs(SOIL_NOISE.noise(x, z));
                    if (cx != dx) soil = Mth.clampedMap(Math.abs(cx - dx), 0, 4, soil, edge);
                    if (cz != dz) soil = Mth.clampedMap(Math.abs(cz - dz), 0, 4, soil, edge);
                }
                if (soil < .5) continue;
                final int surface = site.level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
                for (int y = surface - height; y <= surface; y++)
                {
                    final BlockPos at = new BlockPos(x, y, z);
                    final BlockState replacement = replacements.get(site.level.getBlockState(at).getBlock());
                    if (replacement != null) site.level.setBlock(at, replacement, 2);
                }
            }
        }
    }

    private static double smooth(double value) { return 3 * value * value - 2 * value * value * value; }

    private static void placeFallenTree(List<Entry> entries, Site site, RandomSource random)
    {
        final BlockPos start = site.sample(random, Heightmap.Types.OCEAN_FLOOR);
        final BlockState ground = site.level.getBlockState(start.below());
        if (!ground.is(BUSH_GROUND) && !ground.is(SEA_BUSH_GROUND)) return;
        final Entry entry = select(entries, site.at(start), random);
        if (entry == null || entry.fallenChance() <= 0 || random.nextInt(entry.fallenChance()) != 0) return;
        final JsonObject data = ENTRY_DATA.get(entry);
        if (!data.has("fallen_log")) return;
        final String logName = data.get("fallen_log").getAsString();
        if (!logName.startsWith("tfc:")) return;
        final Direction direction = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        final BlockState log = LFC.block(logName.substring(4)).defaultBlockState().setValue(RotatedPillarBlock.AXIS, direction.getAxis());
        final int length = 4 + random.nextInt(10);
        int valid = 0, left = -1, right = -1;
        for (; valid < length; valid++)
        {
            final BlockPos at = start.relative(direction, valid);
            final BlockState state = site.level.getBlockState(at);
            if (!worldgenReplaceable(state) && !state.is(BlockTags.LEAVES)) break;
            final BlockPos below = at.below();
            if (site.level.getBlockState(below).isFaceSturdy(site.level, below, Direction.UP))
            {
                if (left < 0) left = valid;
                right = valid;
            }
        }
        if (valid < 3 || left < 0 || left > valid / 2 || right < valid / 2) return;
        for (int i = 0; i < valid; i++) site.level.setBlock(start.relative(direction, i), log, 2);
    }

    static void grow(String species, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (level.hasChunksAt(pos.offset(-16, 0, -16), pos.offset(16, 0, 16)))
            placeTree(level, pos, random, TREES.get("tfc:tree/" + species));
    }

    private static boolean placeKrummholz(WorldGenLevel level, BlockPos pos, RandomSource random, JsonObject config)
    {
        final JsonObject height = config.getAsJsonObject("height");
        final int count = random.nextIntBetweenInclusive(height.get("min_inclusive").getAsInt(), height.get("max_inclusive").getAsInt());
        final BlockState below = level.getBlockState(pos.below());
        final boolean stone = config.has("spawns_on_stone") && config.get("spawns_on_stone").getAsBoolean();
        final boolean gravel = config.has("spawns_on_gravel") && config.get("spawns_on_gravel").getAsBoolean();
        if (!below.is(TREE_GROUND) && !(stone && below.is(STONES))
            && !(gravel && below.is(GRAVELS))) return false;
        final BlockState block = LFC.block(config.get("block").getAsString().substring(4)).defaultBlockState();
        if (!block.canSurvive(level, pos) || !level.getFluidState(pos).isEmpty()) return false;
        int actual = 0;
        for (; actual < count; actual++)
        {
            final BlockPos at = pos.above(actual);
            final BlockState existing = level.getBlockState(at);
            if (!level.isInsideBuildHeight(at.getY()) || !worldgenReplaceable(existing)) break;
        }
        if (actual == 0) return false;
        for (int i = 0; i < actual; i++)
            level.setBlock(pos.above(i), block.setValue(Krummholz.TIP, i == actual - 1).setValue(Krummholz.BOTTOM, i == 0), 2);
        return true;
    }

    private static boolean placeTree(WorldGenLevel level, BlockPos pos, RandomSource random, JsonObject config)
    {
        if (config == null || !level.isInsideBuildHeight(pos.getY())) return false;
        final StructurePlaceSettings settings = TreeHelpers.getPlacementSettings(level, ChunkPos.containing(pos), random);
        final StructureTemplateManager manager = level.getLevel().getStructureTemplateManager();
        final boolean stacked = config.has("layers");
        final StructureTemplate base = config.has("structures") ? pick(manager, random, config.getAsJsonArray("structures"))
            : config.has("base") ? manager.get(Identifier.parse(config.get("base").getAsString())).orElse(null) : null;
        final StructureTemplate overlay = config.has("overlay") ? manager.get(Identifier.parse(config.get("overlay").getAsString())).orElse(null) : null;
        if (!stacked && (base == null || config.has("overlay") && overlay == null)) return false;
        final JsonObject placement = config.getAsJsonObject("placement");
        final int width = placement.get("width").getAsInt(), height = placement.get("height").getAsInt();
        final String ground = placement.has("ground_type") ? placement.get("ground_type").getAsString() : "normal";
        final boolean floating = ground.equals("floating");
        final boolean waterBase = ground.equals("shallow_water") || ground.equals("submerged") || ground.equals("submerged_allow_saltwater");
        final boolean underwater = ground.equals("submerged") || ground.equals("submerged_allow_saltwater");
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        boolean checkedFloating = false;
        for (int x = (1 - width) / 2; x <= width / 2 && !checkedFloating; x++)
        {
            for (int z = (1 - width) / 2; z <= width / 2; z++)
            {
                cursor.set(x, 0, z);
                TreeHelpers.transformMutable(cursor, settings.getMirror(), settings.getRotation());
                cursor.move(pos);
                if (floating)
                {
                    boolean supported = false;
                    for (int i = 0; i <= 3; i++)
                    {
                        if (!worldgenReplaceable(level.getBlockState(cursor))) return false;
                        cursor.move(Direction.DOWN);
                        final BlockState below = level.getBlockState(cursor);
                        if (below.is(BUSH_GROUND) || below.is(SEA_BUSH_GROUND)
                            || below.getFluidState().is(ANY_INFINITE_WATER))
                        {
                            supported = true;
                            break;
                        }
                    }
                    if (!supported) return false;
                    checkedFloating = true;
                    break;
                }
                final BlockState here = level.getBlockState(cursor);
                final BlockState below = level.getBlockState(cursor.below());
                final var fluid = here.getFluidState();
                if (underwater && fluid.getType() == RiverWater.RIVER) return false;
                final boolean inWater = fluid.getType() == net.minecraft.world.level.material.Fluids.WATER
                    || underwater && ground.equals("submerged_allow_saltwater") && fluid.getType() == RiverWater.SALT;
                final boolean sapling = here.is(BlockTags.SAPLINGS) || here.getBlock() instanceof net.minecraft.world.level.block.SaplingBlock;
                if (underwater)
                {
                    if (inWater && airOrEmptyFluid(here))
                    {
                        if (!below.is(SEA_BUSH_GROUND)) return false;
                    }
                    else if (!fluid.isEmpty() || !(here.isAir() || sapling) || !below.is(TREE_GROUND)) return false;
                }
                else
                {
                    if (!(waterBase && inWater && airOrEmptyFluid(here)) && !here.isAir() && !sapling) return false;
                    if (!below.is(TREE_GROUND) && !(ground.equals("sand") && below.is(BlockTags.SAND))
                        && !(waterBase && inWater && below.is(SEA_BUSH_GROUND))) return false;
                }
            }
        }
        if (!stacked)
        {
            for (int x = (1 - width) / 2; x <= width / 2; x++)
                for (int z = (1 - width) / 2; z <= width / 2; z++)
                    for (int y = 1; y < height; y++)
                    {
                        cursor.set(x, y, z);
                        TreeHelpers.transformMutable(cursor, settings.getMirror(), settings.getRotation());
                        cursor.move(pos);
                        final BlockState state = level.getBlockState(cursor);
                        if (!(underwater ? airOrEmptyFluid(state) : state.isAir())) return false;
                    }
        }
        final JsonObject trunk = config.getAsJsonObject("trunk");
        final JsonObject roots = config.getAsJsonObject("root_system");
        if (level.getBlockState(pos).is(BlockTags.SAPLINGS)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        BlockPos start = roots == null ? pos : placeRoots(level, pos, random, roots);
        if (trunk != null)
        {
            final String name = trunk.getAsJsonObject("state").get("Name").getAsString().substring(4);
            final TreeHelpers.TrunkConfig cfg = new TreeHelpers.TrunkConfig(LFC.block(name).defaultBlockState(),
                trunk.get("min_height").getAsInt(), trunk.get("max_height").getAsInt(), trunk.get("wide").getAsBoolean());
            start = start.above(TreeHelpers.placeTrunk(level, start, random, settings, cfg));
        }
        if (stacked)
        {
            for (var node : config.getAsJsonArray("layers"))
            {
                final JsonObject layer = node.getAsJsonObject();
                final int min = layer.get("min_count").getAsInt(), max = layer.get("max_count").getAsInt();
                final int count = min == max ? min : min + random.nextInt(max - min + 1);
                for (int i = 0; i < count; i++)
                {
                    final StructureTemplate template = pick(manager, random, layer.getAsJsonArray("templates"));
                    if (template == null) return false;
                    TreeHelpers.placeTemplate(template, settings, level, start.subtract(TreeHelpers.transformCenter(template.getSize(), settings)));
                    start = start.above(template.getSize().getY());
                }
            }
        }
        else
        {
            TreeHelpers.placeTemplate(base, settings, level, start.subtract(TreeHelpers.transformCenter(base.getSize(), settings)));
            if (overlay != null)
            {
                settings.addProcessor(new BlockRotProcessor(config.has("overlay_integrity") ? config.get("overlay_integrity").getAsFloat() : 0.5f));
                TreeHelpers.placeTemplate(overlay, settings, level, start.subtract(TreeHelpers.transformCenter(overlay.getSize(), settings)));
            }
        }
        return true;
    }

    private static JsonArray rootRule(BlockState state, JsonObject config)
    {
        final String key = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        JsonArray match = null;
        for (var node : config.getAsJsonArray("blocks"))
        {
            final JsonObject entry = node.getAsJsonObject();
            for (var input : entry.getAsJsonArray("replace"))
                if (input.getAsString().equals(key))
                    match = entry.getAsJsonArray("with");
        }
        return match;
    }

    private static BlockState weightedState(JsonArray choices, RandomSource random)
    {
        // IWeighted.get(RandomSource) consumes a double even for a singleton.
        final double value = random.nextDouble();
        if (choices.size() == 1) return GeologyVein.blockState(choices.get(0).getAsJsonObject().get("block"));
        double total = 0;
        for (var element : choices)
        {
            final JsonObject entry = element.getAsJsonObject();
            total += Math.max(0, entry.has("weight") ? entry.get("weight").getAsDouble() : 1);
        }
        double cumulative = 0;
        for (var element : choices)
        {
            final JsonObject entry = element.getAsJsonObject();
            cumulative += Math.max(0, entry.has("weight") ? entry.get("weight").getAsDouble() : 1);
            if (cumulative > value * total) return GeologyVein.blockState(entry.get("block"));
        }
        throw new IllegalArgumentException("Empty weighted tree state list");
    }

    private static BlockPos placeRoots(WorldGenLevel level, BlockPos pos, RandomSource random, JsonObject config)
    {
        final int width = config.has("width") ? config.get("width").getAsInt() : 4;
        final int height = config.has("height") ? config.get("height").getAsInt() : 3;
        if (config.has("special_placer"))
        {
            final BlockPos origin = pos.above(random.nextInt(4));
            final float skew = config.getAsJsonObject("special_placer").get("skew_chance").getAsFloat();
            final List<BlockPos> positions = new ArrayList<>();
            positions.add(origin.below());
            final Direction guaranteed = Direction.Plane.HORIZONTAL.getRandomDirection(random);
            for (Direction direction : Direction.Plane.HORIZONTAL)
            {
                if (direction == guaranteed || random.nextInt(3) > 0)
                    simulateRoots(level, random, origin.relative(direction), direction, origin, positions, new int[]{0}, 0, width, height, skew, config);
                positions.add(origin.relative(direction));
            }
            for (BlockPos at : positions) placeRoot(level, at, config, random);
            return origin;
        }
        final int tries = config.has("tries") ? config.get("tries").getAsInt() : 5;
        for (int i = 0; i < tries; i++)
        {
            final int dx = random.nextInt(width) - random.nextInt(width);
            final int dz = random.nextInt(width) - random.nextInt(width);
            final int dy = -random.nextInt(height);
            final BlockPos at = pos.below().offset(dx, dy, dz);
            final JsonArray rule = rootRule(level.getBlockState(at), config);
            if (rule != null) level.setBlock(at, weightedState(rule, random), 3);
        }
        return pos;
    }

    private static boolean simulateRoots(WorldGenLevel level, RandomSource random, BlockPos pos, Direction direction,
        BlockPos origin, List<BlockPos> positions, int[] count, int length, int width, int height, float skew, JsonObject config)
    {
        if (length == height || count[0] > height) return false;
        final BlockPos down = pos.below(), sideways = pos.relative(direction);
        final int distance = pos.distManhattan(origin);
        final List<BlockPos> next;
        if (distance > width - 3 && distance <= width)
            next = random.nextFloat() < skew ? List.of(down, sideways.below()) : List.of(down);
        else if (distance > width || random.nextFloat() < skew) next = List.of(down);
        else next = List.of(random.nextBoolean() ? sideways : down);
        for (BlockPos at : next)
        {
            if (canPlaceRoot(level, at, config))
            {
                positions.add(at);
                count[0]++;
                if (!simulateRoots(level, random, at, direction, origin, positions, count, length + 1, width, height, skew, config)) return false;
            }
        }
        return true;
    }

    private static boolean canPlaceRoot(WorldGenLevel level, BlockPos pos, JsonObject config)
    {
        final BlockState state = level.getBlockState(pos);
        return worldgenReplaceable(state) || rootRule(state, config) != null;
    }

    private static void placeRoot(WorldGenLevel level, BlockPos pos, JsonObject config, RandomSource random)
    {
        if (!level.isInsideBuildHeight(pos.getY()) || !canPlaceRoot(level, pos, config)) return;
        final BlockState state = level.getBlockState(pos);
        final JsonArray rule = rootRule(state, config);
        BlockState root = rule == null ? LFC.block("tree_roots").defaultBlockState() : weightedState(rule, random);
        if (root.hasProperty(WoodWater.FLUID)) root = root.setValue(WoodWater.FLUID, WoodWater.of(state.getFluidState()));
        else if (root.hasProperty(BlockStateProperties.WATERLOGGED))
            root = root.setValue(BlockStateProperties.WATERLOGGED, state.getFluidState().getType() == net.minecraft.world.level.material.Fluids.WATER);
        level.setBlock(pos, root, 19);
    }

    private static StructureTemplate pick(StructureTemplateManager manager, RandomSource random, JsonArray names)
    {
        return manager.get(Identifier.parse(names.get(random.nextInt(names.size())).getAsString())).orElse(null);
    }
}
