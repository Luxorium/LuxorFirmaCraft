/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BambooLeaves;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.Fluids;
import net.dries007.tfc.fabric.world.Seed;
import net.dries007.tfc.fabric.world.biome.BiomeNoise;
import net.dries007.tfc.fabric.world.noise.Metaballs2D;
import net.dries007.tfc.fabric.world.noise.Metaballs3D;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoise;

/**
 * Runs the original placed and configured feature data directly. Placement steps are evaluated depth first, in the
 * original order, with one random source, exactly as the nested placement streams of the original did.
 */
record SurfaceFeatures(String group) implements Feature
{
    private static final MapCodec<SurfaceFeatures> CODEC = Codec.STRING.fieldOf("group").xmap(SurfaceFeatures::new, SurfaceFeatures::group);
    private static final Map<JsonObject, Object> PARSED = java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());
    private static JsonObject placed, configured;

    static void register()
    {
        final JsonObject data = Geology.template("surface_features");
        placed = data.getAsJsonObject("placed");
        configured = data.getAsJsonObject("configured");
        Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("surface_decoration"), CODEC);
    }

    /** Every upstream placed feature that this type runs. */
    static Set<String> groups() { return placed.keySet(); }

    @Override public MapCodec<SurfaceFeatures> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin)
    {
        if (!(generator instanceof TFCChunkGenerator) || !placed.has(group)) return false;
        return new Run(level, generator, random, new Vegetation.Site(level, origin, generator.getSeaLevel())).placed(group, origin);
    }

    /** Places the configured feature at a position, without its placement steps. */
    static boolean generate(String name, WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos)
    {
        return new Run(level, generator, random, new Vegetation.Site(level, pos, generator.getSeaLevel())).configured(name, pos);
    }

    static JsonObject json(String kind, String name) { return (kind.equals("placed") ? placed : configured).getAsJsonObject(name); }

    @SuppressWarnings("unchecked")
    private static <T> T parsed(JsonObject key, Supplier<T> factory) { return (T) PARSED.computeIfAbsent(key, k -> factory.get()); }

    private static String type(JsonObject node)
    {
        final String type = node.get("type").getAsString();
        return type.substring(type.indexOf(':') + 1);
    }

    private static int integer(JsonObject node, String key, int fallback) { return node.has(key) ? node.get(key).getAsInt() : fallback; }
    private static float number(JsonObject node, String key, float fallback) { return node.has(key) ? node.get(key).getAsFloat() : fallback; }
    private static TagKey<Block> tag(String id) { return TagKey.create(Registries.BLOCK, Identifier.parse(id)); }
    private static RandomSource fork(RandomSource random) { return new XoroshiroRandomSource(random.nextLong(), random.nextLong()); }
    private static int triangle(RandomSource random, int range) { return random.nextInt(range) - random.nextInt(range); }

    private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value)
    { return property.getValue(value).map(v -> state.setValue(property, v)).orElse(null); }

    /** Matches the original fill helper: null if the state cannot hold the fluid. */
    private static BlockState fill(BlockState state, net.minecraft.world.level.material.FluidState fluid)
    {
        final var content = GroundFluidBlock.Content.of(fluid);
        final Property<?> property = state.getBlock().getStateDefinition().getProperty("fluid");
        if (property == null) return fluid.isEmpty() ? state : null;
        return content == null ? null : with(state, property, content.getSerializedName());
    }

    static BlockState rootedSoil(BlockState soil) { return Run.rooted(soil); }

    private record Run(WorldGenLevel level, ChunkGenerator generator, RandomSource random, Vegetation.Site site)
    {
        boolean placed(String name, BlockPos origin)
        {
            final JsonObject feature = placed.getAsJsonObject(name);
            final String target = feature.get("feature").getAsString();
            final boolean[] any = {false};
            step(feature.getAsJsonArray("placement"), 0, origin, pos -> any[0] |= configured(target, pos));
            return any[0];
        }

        private void step(JsonArray steps, int index, BlockPos pos, Consumer<BlockPos> output)
        {
            if (index == steps.size()) { output.accept(pos); return; }
            final JsonObject step = steps.get(index).getAsJsonObject();
            final Consumer<BlockPos> next = at -> step(steps, index + 1, at, output);
            switch (type(step))
            {
                case "count" -> { for (int i = 0, n = step.get("count").getAsInt(); i < n; i++) next.accept(pos); }
                case "rarity_filter" -> { if (random.nextFloat() < 1f / step.get("chance").getAsInt()) next.accept(pos); }
                case "in_square" -> {
                    final int x = random.nextInt(16) + pos.getX(), z = random.nextInt(16) + pos.getZ();
                    next.accept(new BlockPos(x, pos.getY(), z));
                }
                case "heightmap" -> {
                    final int y = level.getHeight(Heightmap.Types.valueOf(step.get("heightmap").getAsString()), pos.getX(), pos.getZ());
                    if (y > level.getMinY()) next.accept(pos.atY(y));
                }
                case "height_range" -> {
                    final JsonObject height = step.getAsJsonObject("height");
                    next.accept(pos.atY(random.nextIntBetweenInclusive(height.getAsJsonObject("min_inclusive").get("absolute").getAsInt(),
                        height.getAsJsonObject("max_inclusive").get("absolute").getAsInt())));
                }
                case "noise_based_count" -> {
                    final double factor = step.get("noise_factor").getAsDouble();
                    final double noise = Biome.BIOME_INFO_NOISE.get(pos.getX() / factor, pos.getZ() / factor);
                    final int n = (int) Math.ceil((noise + step.get("noise_offset").getAsDouble()) * step.get("noise_to_count_ratio").getAsInt());
                    for (int i = 0; i < n; i++) next.accept(pos);
                }
                case "random_offset" -> {
                    final int x = pos.getX() + sample(step, "xz_spread"), y = pos.getY() + sample(step, "y_spread");
                    next.accept(new BlockPos(x, y, pos.getZ() + sample(step, "xz_spread")));
                }
                case "environment_scan" -> {
                    final BlockPos found = scan(step, pos);
                    if (found != null) next.accept(found);
                }
                case "block_predicate_filter" -> { if (test(step.getAsJsonObject("predicate"), pos)) next.accept(pos); }
                case "on_top" -> { if (test(step.getAsJsonObject("predicate"), pos.below())) next.accept(pos); }
                case "underground" -> { if (pos.getY() < level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, pos.getX(), pos.getZ())) next.accept(pos); }
                case "climate" -> {
                    final var climate = parsed(step, () -> {
                        final JsonObject wrapper = new JsonObject();
                        wrapper.add("climate", step);
                        return Vegetation.climate(wrapper);
                    });
                    if (site.at(pos).allows(climate, step.has("fuzzy") && step.get("fuzzy").getAsBoolean(), random)) next.accept(pos);
                }
                case "carving_mask" -> {
                    final var chunk = level.getChunk(pos);
                    final var mask = CaveMask.get(chunk);
                    final int min = bound(step.getAsJsonObject("min_y"), mask.minY()), max = bound(step.getAsJsonObject("max_y"), mask.minY());
                    final int x = chunk.getPos().getMinBlockX(), z = chunk.getPos().getMinBlockZ();
                    for (int bit = mask.bits().nextSetBit(0); bit >= 0; bit = mask.bits().nextSetBit(bit + 1))
                    {
                        final int y = mask.minY() + (bit >> 8);
                        if (y >= min && y <= max) next.accept(new BlockPos(x + (bit & 15), y, z + ((bit >> 4) & 15)));
                    }
                }
                case "flat_enough" -> {
                    for (int y = 0; y < 4; y++) if (flat(pos.below(y), step.get("flatness").getAsFloat())) { next.accept(pos.below(y)); return; }
                }
                case "intertidal" -> {
                    final int diff = (int) (pos.getY() - BiomeNoise.shoreTideLevelNoise(Seed.of(level.getSeed())).noise(pos.getX(), pos.getZ()));
                    if (diff >= integer(step, "min_elevation", -64) && diff <= integer(step, "max_elevation", 320)) next.accept(pos);
                }
                case "atoll" -> {
                    final var sampler = CenteredFeatureNoise.atolls(Seed.unsafeOf(level.getSeed()));
                    final var biome = VolcanicCenterPlacement.extension(level, pos);
                    if (biome == null || !sampler.isValidBiome(biome)) return;
                    final float easing = sampler.calculateEasing(pos, biome);
                    if (easing > number(step, "min_easing", 0f) && easing < number(step, "max_easing", 1f)) next.accept(pos);
                }
                default -> throw new IllegalStateException("Unsupported surface placement: " + step);
            }
        }

        private static int bound(JsonObject node, int minY)
        { return node.has("absolute") ? node.get("absolute").getAsInt() : minY + node.get("above_bottom").getAsInt(); }

        private int sample(JsonObject node, String key)
        {
            if (node.get(key).isJsonPrimitive()) return node.get(key).getAsInt();
            final JsonObject value = node.getAsJsonObject(key);
            if (!type(value).equals("clamped_normal")) throw new IllegalStateException("Unsupported spread: " + value);
            return (int) Math.clamp(Mth.normal(random, value.get("mean").getAsFloat(), value.get("deviation").getAsFloat()),
                value.get("min_inclusive").getAsFloat(), value.get("max_inclusive").getAsFloat());
        }

        private BlockPos scan(JsonObject step, BlockPos pos)
        {
            final JsonObject allowed = step.getAsJsonObject("allowed_search_condition"), target = step.getAsJsonObject("target_condition");
            if (!test(allowed, pos)) return null;
            final Direction direction = step.get("direction_of_search").getAsString().equals("down") ? Direction.DOWN : Direction.UP;
            final BlockPos.MutableBlockPos cursor = pos.mutable();
            for (int i = 0, steps = step.get("max_steps").getAsInt(); i < steps; i++)
            {
                if (test(target, cursor)) return cursor.immutable();
                cursor.move(direction);
                if (!level.isInsideBuildHeight(cursor.getY())) return null;
                if (!test(allowed, cursor)) break;
            }
            return test(target, cursor) ? cursor.immutable() : null;
        }

        private boolean flat(BlockPos pos, float flatness)
        {
            int count = 0;
            for (BlockPos at : BlockPos.betweenClosed(pos.offset(-2, 0, -2), pos.offset(2, 0, 2)))
            {
                final BlockState state = level.getBlockState(at);
                if (!state.isAir() && state.getFluidState().isEmpty()) count++;
            }
            return count / 25f > flatness;
        }

        private boolean test(JsonObject predicate, BlockPos pos)
        {
            final BlockState at = level.getBlockState(pos);
            return switch (type(predicate))
            {
                case "replaceable" -> ForestTrees.worldgenReplaceable(at);
                case "air_or_empty_fluid" -> StoneFalling.isAirOrEmptyFluid(at);
                case "solid" -> at.isSolid();
                case "matching_block_tag" -> at.is(tag(predicate.get("tag").getAsString()));
                case "matching_blocks" -> {
                    final String name = BuiltInRegistries.BLOCK.getKey(at.getBlock()).toString();
                    for (var block : predicate.getAsJsonArray("blocks")) if (block.getAsString().equals(name)) yield true;
                    yield false;
                }
                case "would_survive" -> state(predicate.getAsJsonObject("state")).canSurvive(level, pos);
                case "would_survive_with_fluid" -> {
                    final BlockState filled = fill(state(predicate.getAsJsonObject("state")), at.getFluidState());
                    yield filled != null && filled.canSurvive(level, pos);
                }
                default -> throw new IllegalStateException("Unsupported surface predicate: " + predicate);
            };
        }

        private static BlockState state(JsonObject node) { return parsed(node, () -> GeologyVein.blockState(node)); }

        boolean configured(String name, BlockPos pos)
        {
            final JsonObject feature = configured.getAsJsonObject(name), config = feature.getAsJsonObject("config");
            return switch (type(feature))
            {
                case "random_patch" -> {
                    final int xz = integer(config, "xz_spread", 7) + 1, y = integer(config, "y_spread", 3) + 1;
                    final String inner = config.get("feature").getAsString();
                    boolean any = false;
                    for (int i = 0, tries = integer(config, "tries", 128); i < tries; i++)
                    {
                        final int dx = triangle(random, xz), dy = triangle(random, y), dz = triangle(random, xz);
                        any |= placed(inner, pos.offset(dx, dy, dz));
                    }
                    yield any;
                }
                case "simple_block" -> {
                    final BlockState state = state(config.getAsJsonObject("to_place").getAsJsonObject("state"));
                    yield state.canSurvive(level, pos) && level.setBlock(pos, state, 2);
                }
                case "block_with_fluid" -> {
                    final BlockState state = fill(state(config.getAsJsonObject("to_place").getAsJsonObject("state")), level.getFluidState(pos));
                    yield state != null && state.canSurvive(level, pos) && level.setBlock(pos, state, 2);
                }
                case "soil_disc" -> new GeologyDeposit(parsed(config, () -> GeologyDeposit.Config.CODEC.parse(JsonOps.INSTANCE, config).getOrThrow()))
                    .place(level, generator, random, pos);
                case "creeping_plant" -> creeping(config, pos);
                case "creeping_ocean_plant" -> OceanPlantWorldgen.creeping(level, pos, random, config);
                case "rotatable_water_plant" -> rotatable(config, pos);
                case "twisting_vines", "weeping_vines" -> PlantColumnWorldgen.place(level, pos, random, feature);
                case "vines" -> vines(config, pos);
                case "bamboo" -> bamboo(config, pos);
                case "boulder" -> boulder(config, pos, false);
                case "baby_boulder" -> boulder(config, pos, true);
                case "powder_snow" -> powderSnow(config, pos);
                case "cave_vegetation" -> caveVegetation(config, pos);
                case "tide_pool" -> tidePool(pos);
                case "sea_stacks" -> seaStacks(pos);
                case "ice_and_snow" -> true; // The original feature does nothing. Climate ticks place ice and snow.
                default -> throw new IllegalStateException("Unsupported surface feature: " + feature);
            };
        }

        private void set(BlockPos pos, BlockState state) { level.setBlock(pos, state, 3); }

        private GeologyLayers.Rock rock(BlockPos pos)
        {
            return site.region.layers.column(site.region, pos.getX(), pos.getZ(), 0, 0, 0)[0];
        }

        private boolean creeping(JsonObject config, BlockPos pos)
        {
            final var plant = (WildPlant.Creeping) block(config.get("block").getAsString());
            final int radius = config.get("radius").getAsInt(), height = config.get("height").getAsInt();
            final float integrity = number(config, "integrity", 1f);
            final double tideHeight = config.get("tide_height").getAsInt() + 0.5;
            final var tide = BiomeNoise.shoreTideLevelNoise(Seed.of(level.getSeed()));
            final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) for (int y = 0; y < height; y++)
            {
                if (x * x + z * z >= radius * radius || random.nextFloat() >= integrity) continue;
                cursor.setWithOffset(pos, x, y, z);
                if (!ForestTrees.worldgenReplaceable(level.getBlockState(cursor)) || cursor.getY() <= tideHeight + tide.noise(cursor.getX(), cursor.getZ())) continue;
                final BlockState state = plant.connections(level, cursor, plant.defaultBlockState());
                if (!state.isAir()) set(cursor, state);
            }
            return false;
        }

        private static Block block(String id)
        { return BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElseThrow(() -> new IllegalStateException("Unknown block " + id)); }

        private boolean rotatable(JsonObject config, BlockPos origin)
        {
            final BlockPos pos = origin.above(random.nextInt(12));
            if (!ForestTrees.worldgenReplaceable(level.getBlockState(pos))) return false;
            BlockState state = block(config.get("block").getAsString()).defaultBlockState();
            for (Direction direction : Direction.allShuffled(random))
            {
                state = state.setValue(BlockStateProperties.FACING, direction);
                if (!state.canSurvive(level, pos)) continue;
                final var fluid = level.getFluidState(pos);
                final BlockState filled = fill(state, fluid);
                if (filled == null) continue;
                set(pos, filled.setValue(BlockStateProperties.OPEN, GroundFluidBlock.Content.of(fluid) == GroundFluidBlock.Content.SALT_WATER));
                return true;
            }
            return false;
        }

        private boolean vines(JsonObject config, BlockPos pos)
        {
            if (!level.isEmptyBlock(pos)) return false;
            for (Direction direction : Direction.Plane.HORIZONTAL)
            {
                if (!VineBlock.isAcceptableNeighbour(level, pos.relative(direction), direction)) continue;
                final BlockState state = state(config.getAsJsonObject("state")).setValue(VineBlock.getPropertyForFace(direction), true);
                level.setBlock(pos, state, 2);
                final BlockPos.MutableBlockPos cursor = pos.mutable();
                for (int i = 0, length = random.nextInt(14); i < length; i++)
                {
                    if (!level.getBlockState(cursor.move(Direction.DOWN)).isAir()) break;
                    level.setBlock(cursor, state, 2);
                }
                return true;
            }
            return false;
        }

        private boolean bamboo(JsonObject config, BlockPos pos)
        {
            if (!level.isEmptyBlock(pos)) return false;
            if (!Blocks.BAMBOO.defaultBlockState().canSurvive(level, pos)) return true;
            final BlockState trunk = block(config.get("state").getAsString()).defaultBlockState().setValue(BambooStalkBlock.AGE, 1)
                .setValue(BambooStalkBlock.LEAVES, BambooLeaves.NONE).setValue(BambooStalkBlock.STAGE, 0);
            final BlockPos.MutableBlockPos cursor = pos.mutable();
            final int size = random.nextInt(12) + 5;
            if (random.nextFloat() < config.get("probability").getAsFloat())
            {
                final int radius = random.nextInt(4) + 1;
                for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) if (dx * dx + dz * dz <= radius * radius)
                {
                    final int x = pos.getX() + dx, z = pos.getZ() + dz;
                    final BlockPos under = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
                    final BlockState rooted = rooted(level.getBlockState(under));
                    if (rooted != null) level.setBlock(under, rooted, 2);
                }
            }
            for (int i = 0; i < size && level.isEmptyBlock(cursor); i++)
            {
                level.setBlock(cursor, trunk, 2);
                cursor.move(Direction.UP);
            }
            if (cursor.getY() - pos.getY() >= 3)
            {
                final BlockState large = trunk.setValue(BambooStalkBlock.LEAVES, BambooLeaves.LARGE);
                level.setBlock(cursor, large.setValue(BambooStalkBlock.STAGE, 1), 2);
                level.setBlock(cursor.move(Direction.DOWN), large, 2);
                level.setBlock(cursor.move(Direction.DOWN), trunk.setValue(BambooStalkBlock.LEAVES, BambooLeaves.SMALL), 2);
            }
            return true;
        }

        private static final Set<String> ROOTABLE = Set.of("dirt", "grass", "duff", "clay", "clay_grass", "clay_duff");

        private static BlockState rooted(BlockState state)
        {
            final Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
            final int split = id.getPath().indexOf('/');
            if (!id.getNamespace().equals("tfc") || split < 0 || !ROOTABLE.contains(id.getPath().substring(0, split))) return null;
            return BuiltInRegistries.BLOCK.getOptional(LFC.id("rooted_dirt" + id.getPath().substring(split))).map(Block::defaultBlockState).orElse(null);
        }

        private boolean boulder(JsonObject config, BlockPos pos, boolean small)
        {
            final Map<Block, List<BlockState>> mapping = parsed(config, () -> {
                final Map<Block, List<BlockState>> map = new HashMap<>();
                for (var entry : config.getAsJsonArray("states"))
                {
                    final JsonObject node = entry.getAsJsonObject();
                    map.put(block(node.get("rock").getAsString()), node.getAsJsonArray("blocks").asList().stream().map(GeologyVein::blockState).toList());
                }
                return map;
            });
            final GeologyLayers.Rock rock = rock(pos);
            final List<BlockState> states = rock == null ? null : mapping.get(rock.raw().getBlock());
            if (states == null) return false;
            final Supplier<BlockState> state = states.size() == 1 ? states::getFirst : () -> states.get(random.nextInt(states.size()));
            if (small) baby(pos, state);
            else
            {
                final int size = 6 + random.nextInt(4);
                blob(pos, size, new Metaballs3D(fork(random), 6, 8, -0.12f * size, 0.3f * size, 0.3f * size), at -> set(at, state.get()));
            }
            return true;
        }

        private static void blob(BlockPos pos, int size, Metaballs3D noise, Consumer<BlockPos> output)
        {
            final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int x = -size; x <= size; x++) for (int y = -size; y <= size; y++) for (int z = -size; z <= size; z++)
                if (noise.inside(x, y, z)) output.accept(cursor.setWithOffset(pos, x, y, z));
        }

        private void baby(BlockPos pos, Supplier<BlockState> state)
        {
            final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            if (random.nextFloat() < 0.5f)
            {
                set(pos, state.get());
                for (Direction direction : Direction.values()) if (random.nextFloat() < 0.8f) set(cursor.setWithOffset(pos, direction), state.get());
            }
            else if (random.nextFloat() < 0.5f)
            {
                cursor.setWithOffset(pos, 0, -2, 0);
                final int height = 4 + random.nextInt(3);
                for (int i = 0; i < height; i++) { set(cursor, state.get()); cursor.move(0, 1, 0); }
                cursor.setWithOffset(pos, 0, -2, 0).move(Direction.Plane.HORIZONTAL.getRandomDirection(random));
                for (int i = 0; i < height - 2; i++) { set(cursor, state.get()); cursor.move(0, 1, 0); }
            }
            else
            {
                set(pos, state.get());
                set(pos.below(), state.get());
            }
        }

        private boolean powderSnow(JsonObject config, BlockPos pos)
        {
            final BlockState state = state(config.getAsJsonObject("state"));
            final TagKey<Block> replaceable = tag("tfc:powder_snow_replaceable");
            final int size = 6 + random.nextInt(4);
            blob(pos, size, new Metaballs3D(fork(random), 6, 8, -0.15f * size, 0.4f * size, 0.3f * size), at -> {
                if (at.getY() > BiomeNoise.SEA_LEVEL_Y && level.getBlockState(at).is(replaceable)) set(at, state);
            });
            return true;
        }

        private record Weighted(List<BlockState> states, double[] ends)
        {
            BlockState get(double random)
            {
                final double value = random * ends[ends.length - 1];
                for (int i = 0; i < ends.length; i++) if (value < ends[i]) return states.get(i);
                return states.getLast();
            }
        }

        private boolean caveVegetation(JsonObject config, BlockPos pos)
        {
            final Map<Block, Weighted> mapping = parsed(config, () -> {
                final Map<Block, Weighted> map = new HashMap<>();
                for (var entry : config.getAsJsonArray("blocks"))
                {
                    final JsonArray with = entry.getAsJsonObject().getAsJsonArray("with");
                    final double[] ends = new double[with.size()];
                    double total = 0;
                    for (int i = 0; i < ends.length; i++) ends[i] = total += number(with.get(i).getAsJsonObject(), "weight", 1f);
                    final Weighted weighted = new Weighted(with.asList().stream().map(v -> GeologyVein.blockState(v.getAsJsonObject().get("block"))).toList(), ends);
                    for (var replace : entry.getAsJsonObject().getAsJsonArray("replace")) map.put(block(replace.getAsString()), weighted);
                }
                return map;
            });
            final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            final BlockState guano = LFC.block("groundcover/guano").defaultBlockState();
            for (int i = 0; i < 128; i++)
            {
                if (random.nextFloat() < 0.8f)
                {
                    cursor.setWithOffset(pos, triangle(random, 15), -1 * random.nextInt(2) - 1, triangle(random, 15));
                    if (level.isEmptyBlock(cursor))
                    {
                        for (int j = 0; j < 7; j++) if (!level.isEmptyBlock(cursor.move(0, -1, 0))) break;
                        final Weighted states = mapping.get(level.getBlockState(cursor).getBlock());
                        if (states != null) set(cursor, states.get(random.nextDouble()));
                        if (random.nextFloat() < 0.06f && cursor.getY() < 40)
                        {
                            cursor.move(0, 1, 0);
                            if (guano.canSurvive(level, cursor)) set(cursor, guano);
                        }
                    }
                }
                if (random.nextFloat() < 0.003f)
                {
                    cursor.setWithOffset(pos, triangle(random, 15), 4 + random.nextInt(7), triangle(random, 15));
                    if (level.isEmptyBlock(cursor) && stone(cursor.move(0, 1, 0)))
                    {
                        set(cursor, Fluids.WATER.defaultFluidState().createLegacyBlock());
                        level.scheduleTick(cursor.immutable(), Fluids.WATER, 0);
                    }
                }
                if (random.nextFloat() < 0.04f)
                {
                    cursor.setWithOffset(pos, triangle(random, 15), 4 + random.nextInt(7), triangle(random, 15));
                    if (stone(cursor) && level.isEmptyBlock(cursor.move(0, -1, 0)))
                        set(cursor, (random.nextBoolean() ? Blocks.COBWEB : Blocks.HANGING_ROOTS).defaultBlockState());
                }
            }
            return true;
        }

        private boolean stone(BlockPos pos) { return level.getBlockState(pos).is(BlockTags.BASE_STONE_OVERWORLD); }

        private boolean tidePool(BlockPos origin)
        {
            if (origin.getY() > 67 || origin.getY() < 62) return false;
            final boolean rim = random.nextDouble() < 0.9;
            final int rimX = rim ? Mth.nextInt(random, 0, 2) : 0, rimZ = rim ? Mth.nextInt(random, 0, 2) : 0;
            final boolean placeRim = rim && rimX != 0 && rimZ != 0;
            final int sizeX = Mth.nextInt(random, 3, 7), sizeZ = Mth.nextInt(random, 3, 7), max = Math.max(sizeX, sizeZ);
            final GeologyLayers.Rock rock = rock(origin);
            if (rock == null) return false;
            final BlockState water = LFC.block("fluid/salt_water").defaultBlockState();
            final Predicate<BlockState> contents = state -> state.getBlock() == rock.cobble().getBlock() || !state.getFluidState().isEmpty();
            boolean any = false;
            for (BlockPos pos : BlockPos.withinBoxByManhattanDistance(origin, sizeX, 0, sizeZ))
            {
                if (pos.distManhattan(origin) > max) break;
                if (!clear(pos, contents)) continue;
                if (placeRim)
                {
                    any = true;
                    set(pos, rock.raw());
                    if (random.nextFloat() < 0.01f && level.getBlockState(pos.above()).isAir()) set(pos.above(), LFC.block("groundcover/guano").defaultBlockState());
                }
                final BlockPos at = pos.offset(rimX, 0, rimZ);
                if (!clear(at, contents)) continue;
                any = true;
                BlockState state = rock.cobble();
                if (random.nextBoolean())
                {
                    state = water;
                    if (random.nextFloat() < 0.15f)
                    {
                        final BlockState cover = BuiltInRegistries.BLOCK.get(tag("tfc:tide_pool_blocks")).flatMap(set -> set.getRandomElement(random))
                            .map(holder -> holder.value().defaultBlockState()).orElse(water);
                        final BlockState filled = fill(cover, water.getFluidState());
                        if (filled != null) state = filled;
                    }
                }
                set(at, state);
            }
            return any;
        }

        private boolean clear(BlockPos pos, Predicate<BlockState> contents)
        {
            if (contents.test(level.getBlockState(pos))) return false;
            for (Direction direction : Direction.values())
                if (level.getBlockState(pos.relative(direction)).isAir() != (direction == Direction.UP)) return false;
            return true;
        }

        private boolean seaStacks(BlockPos pos)
        {
            if (level.getFluidState(pos).isEmpty() || pos.getY() > generator.getSeaLevel()) return false;
            final GeologyLayers.Rock surface = rock(pos);
            if (surface == null || !surface.hardened().is(tag("tfc:sea_stack_rocks"))) return false;
            final int up = Mth.nextInt(random, 2, 6), radius = Mth.nextInt(random, 3, 6);
            stack(pos.above(up), surface.hardened(), radius, Mth.nextInt(random, 5, 15), false);
            stack(pos.above(up - 1), surface.hardened(), radius / 2, up, true);
            return true;
        }

        private void stack(BlockPos origin, BlockState state, int radius, int height, boolean inverted)
        {
            final Set<Long> accepted = new HashSet<>();
            if (inverted) for (int y = -height; y <= 0; y++) layer(origin, state, radius, height, y, accepted);
            else for (int y = height - 1; y >= 0; y--) layer(origin, state, radius, height, y, accepted);
        }

        private void layer(BlockPos origin, BlockState state, int radius, int height, int y, Set<Long> accepted)
        {
            final int actual = (int) (radius * Mth.abs(height - y) / (float) height);
            final Metaballs2D noise = Metaballs2D.simple(fork(random), actual);
            final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++)
            {
                cursor.setWithOffset(origin, x, y, z);
                final long code = BlockPos.asLong(cursor.getX(), 0, cursor.getZ());
                final boolean known = accepted.contains(code);
                if (!(noise.inside(x, z) || known) || !level.getBlockState(cursor).canBeReplaced()) continue;
                set(cursor, state);
                accepted.add(code);
                if (actual == 1 && random.nextFloat() < 0.4f) return;
            }
        }
    }
}
