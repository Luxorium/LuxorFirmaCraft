/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

final class VegetationPass
{
    private static final Map<String, JsonObject> PASSES = new LinkedHashMap<>();
    private static final Map<String, GeologyVein> VEINS = new ConcurrentHashMap<>();

    static void load(JsonObject data)
    {
        data.getAsJsonObject("feature_passes").entrySet().forEach(entry -> PASSES.put(entry.getKey(), entry.getValue().getAsJsonObject()));
    }

    static boolean has(String group) { return PASSES.containsKey(group); }

    static boolean place(String group, Vegetation.Site site, RandomSource random)
    {
        final JsonObject pass = PASSES.get(group);
        if (group.startsWith("coral_pass/")) return CoralWorldgen.place(group, site, random, pass);
        if (group.equals("column_pass/dry_phragmite")) return PlantColumnWorldgen.dry(site, random, pass);
        if (group.equals("column_pass/liana") || group.equals("column_pass/flame_vine")) return PlantColumnWorldgen.masked(site, random, pass);
        if (group.equals("column_pass/jungle_vines")) return PlantVines.generate(site, random, pass);
        BlockPos pos = site.origin;
        for (var value : pass.getAsJsonArray("placement"))
        {
            final JsonObject modifier = value.getAsJsonObject();
            final String kind = modifier.get("type").getAsString();
            switch (kind)
            {
                case "tfc:climate" -> {
                    final JsonObject wrapper = new JsonObject();
                    wrapper.add("climate", modifier);
                    final boolean fuzzy = modifier.has("fuzzy") && modifier.get("fuzzy").getAsBoolean();
                    if (!site.at(pos).allows(Vegetation.climate(wrapper), fuzzy, random)) return false;
                }
                case "minecraft:heightmap" -> {
                    final Heightmap.Types type = Heightmap.Types.valueOf(modifier.get("heightmap").getAsString());
                    pos = pos.atY(site.level.getHeight(type, pos.getX(), pos.getZ()));
                }
                case "minecraft:in_square" -> pos = pos.offset(random.nextInt(16), 0, random.nextInt(16));
                case "minecraft:rarity_filter" -> {
                    if (random.nextFloat() >= 1f / modifier.get("chance").getAsInt()) return false;
                }
                case "tfc:near_fluid" -> {
                    final int radius = modifier.has("radius") ? modifier.get("radius").getAsInt() : 2;
                    boolean found = false;
                    search: for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) for (int y = 0; y >= -radius; y--)
                    {
                        final var fluid = site.level.getFluidState(pos.offset(x, y, z));
                        if (fluid.isEmpty()) continue;
                        if (!modifier.has("fluids")) { found = true; break search; }
                        final String id = net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(fluid.getType()).toString();
                        for (var allowed : modifier.getAsJsonArray("fluids")) if (id.equals(allowed.getAsString())) { found = true; break search; }
                    }
                    if (!found) return false;
                }
                case "minecraft:height_range" -> {
                    final JsonObject height = modifier.getAsJsonObject("height");
                    final int min = height.getAsJsonObject("min_inclusive").get("absolute").getAsInt();
                    final int max = height.getAsJsonObject("max_inclusive").get("absolute").getAsInt();
                    pos = pos.atY(random.nextIntBetweenInclusive(min, max));
                }
                case "block_predicate_filter" -> {
                    final String predicate = modifier.getAsJsonObject("predicate").get("type").getAsString();
                    if (!predicate.equals("tfc:air_or_empty_fluid"))
                        throw new IllegalStateException("Unsupported vegetation predicate: " + predicate);
                    final BlockState state = site.level.getBlockState(pos);
                    if (!state.isAir() && !KelpColumns.emptyFluid(state)) return false;
                }
                default -> throw new IllegalStateException("Unsupported fruit placement modifier: " + kind);
            }
        }
        final JsonObject feature = pass.getAsJsonObject("feature");
        final JsonObject config = feature.getAsJsonObject("config");
        if (group.startsWith("water_pass/") || group.startsWith("extra_patch/")) return VegetationWater.place(site.level, pos, random, pass);
        return switch (feature.get("type").getAsString())
        {
            case "tfc:spreading_bush" -> bush(site.level, pos, random, config);
            case "tfc:bananas" -> BananaPlants.generate(site.level,pos,random);
            case "tfc:fruit_trees" -> tree(site.level, pos, random, config);
            case "tfc:creeping_ocean_plant" -> OceanPlantWorldgen.creeping(site.level,pos,random,config);
            case "tfc:weeping_vines", "tfc:twisting_vines" -> PlantColumnWorldgen.place(site.level, pos, random, feature);
            case "tfc:kelp" -> KelpColumns.place(site.level, pos, random, config);
            case "minecraft:random_patch" -> strawberry(site.level, pos, random, config);
            case "tfc:cluster_vein", "tfc:disc_vein", "tfc:pipe_vein", "tfc:kaolin_disc_vein" -> vein(group, site.level, pos, random);
            default -> throw new IllegalStateException("Unsupported fruit feature: " + feature.get("type"));
        };
    }

    private static boolean replaceable(WorldGenLevel level, BlockPos pos)
    {
        final BlockState state = level.getBlockState(pos);
        return state.isAir() || state.canBeReplaced();
    }

    private static boolean bush(WorldGenLevel level, BlockPos origin, RandomSource random, JsonObject config)
    {
        final String path = config.get("block").getAsString().substring(4);
        final Block block = LFC.block(path), cane = LFC.block(path + "_cane");
        final BlockState state = block.defaultBlockState();
        boolean placed = false;
        for (int i = 0; i < 5; i++)
        {
            BlockPos pos = origin.offset(random.nextInt(3) - random.nextInt(3), random.nextInt(2) - random.nextInt(2),
                random.nextInt(3) - random.nextInt(3));
            if (!state.canSurvive(level, pos) || level.getBlockState(pos.below()).is(block)) continue;
            final int height = 1 + random.nextInt(3);
            for (int y = 0; y < height; y++)
            {
                if (!replaceable(level, pos)) break;
                final int stage = height - y - 1;
                level.setBlock(pos, state.setValue(BerryPlants.STAGE, stage), 2);
                placed = true;
                final Direction direction = Direction.Plane.HORIZONTAL.getRandomDirection(random);
                final BlockPos at = pos.relative(direction);
                if (stage > 0 && replaceable(level, at)) level.setBlock(at, cane.defaultBlockState().setValue(BerryPlants.FACING, direction), 2);
                pos = pos.above();
            }
        }
        return placed;
    }

    private static boolean tree(WorldGenLevel level, BlockPos pos, RandomSource random, JsonObject config)
    {
        if (!BerryPlants.soil(level.getBlockState(pos.below()))) return false;
        for (int y = 0; y < 10; y++) if (!replaceable(level, pos.above(y))) return false;
        final Block block = LFC.block(config.get("state").getAsString().substring(4));
        if (!(block instanceof BerryBranch.Growing branch)) return false;
        final BlockState state = branch.naturalState(2 + random.nextInt(3));
        if (!level.setBlock(pos, state, 2)) return false;
        if (level.getBlockEntity(pos) instanceof BerryData data)
        {
            data.tick -= 300L * CalendarDate.DAY;
            data.setChanged();
        }
        level.scheduleTick(pos, block, 1);
        return true;
    }

    private static boolean vein(String group, WorldGenLevel level, BlockPos pos, RandomSource random)
    {
        final var chunk = level.getChunk(pos);
        if (chunk.getPersistedStatus().isAfter(net.minecraft.world.level.chunk.status.ChunkStatus.FEATURES)) return false;
        final var chunkPos = chunk.getPos();
        final String name = group.substring("vein_pass/".length());
        VEINS.computeIfAbsent(name, GeologyVein::new).generatePlaced(level, chunk, random, chunkPos.getMinBlockX(), chunkPos.getMinBlockZ());
        return true;
    }

    private static boolean strawberry(WorldGenLevel level, BlockPos origin, RandomSource random, JsonObject config)
    {
        final BlockState state = LFC.block(config.get("feature").getAsString().substring(4)).defaultBlockState();
        final int tries = config.has("tries") ? config.get("tries").getAsInt() : 128;
        final int spread = (config.has("xz_spread") ? config.get("xz_spread").getAsInt() : 7) + 1;
        final int ySpread = (config.has("y_spread") ? config.get("y_spread").getAsInt() : 3) + 1;
        boolean placed = false;
        for (int i = 0; i < tries; i++)
        {
            final int x = origin.getX() + random.nextInt(spread) - random.nextInt(spread);
            random.nextInt(ySpread); random.nextInt(ySpread);
            final int z = origin.getZ() + random.nextInt(spread) - random.nextInt(spread);
            final BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z), z);
            if (ForestTrees.worldgenReplaceable(level.getBlockState(at)) && state.canSurvive(level, at)) placed |= level.setBlock(at, state, 2);
        }
        return placed;
    }
}
