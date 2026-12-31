/* Licensed under the EUPL, Version 1.2. Ported from TFC HotSpringFeature and FissureFeature. */
package net.dries007.tfc.fabric;

import java.util.*;
import com.google.gson.*;
import com.mojang.serialization.*;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.*;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.*;
import net.dries007.tfc.fabric.world.noise.Metaballs2D;
import net.dries007.tfc.fabric.world.placement.ClimatePlacement;

final class HydrothermalSpring implements Feature
{
    private static final TagKey<Block> COLD_OCEAN = TagKey.create(Registries.BLOCK, LFC.id("cold_ocean_blocks"));
    private record Spec(String kind, Dynamic<?> config, Optional<Dynamic<?>> climate) {
        static final Codec<Spec> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("kind").forGetter(Spec::kind),
            Codec.PASSTHROUGH.fieldOf("config").forGetter(Spec::config),
            Codec.PASSTHROUGH.optionalFieldOf("climate").forGetter(Spec::climate)
        ).apply(i, Spec::new));
    }
    static final MapCodec<HydrothermalSpring> CODEC = Spec.CODEC.comapFlatMap(HydrothermalSpring::decode, s -> s.spec).fieldOf("spring");
    private final Spec spec;
    private final SpringConfig config;
    private final FissureConfig fissure;
    private final ClimatePlacement climate;
    private final boolean fuzzy;
    private HydrothermalSpring(Spec spec, SpringConfig config, FissureConfig fissure, ClimatePlacement climate, boolean fuzzy) {
        this.spec = spec; this.config = config; this.fissure = fissure; this.climate = climate; this.fuzzy = fuzzy;
    }
    static void register() { Registry.register(BuiltInRegistries.FEATURE_TYPE, LFC.id("hydrothermal_spring"), CODEC); }
    @Override public MapCodec<HydrothermalSpring> codec() { return CODEC; }
    private static DataResult<HydrothermalSpring> decode(Spec spec) {
        try {
            if (!spec.kind.equals("hot_spring") && !spec.kind.equals("fissure")) throw new IllegalArgumentException("Unknown spring kind " + spec.kind);
            final JsonObject node = spec.config.convert(JsonOps.INSTANCE).getValue().getAsJsonObject();
            int radius = integer(node, "radius", 14);
            if (radius < 1 || (spec.kind.equals("hot_spring") && radius > 16)) throw new IllegalArgumentException("invalid radius");
            final SpringConfig config = new SpringConfig(GeologyVein.blockState(node.get("fluid_state")), radius,
                node.has("decoration") ? Optional.of(decoration(node.getAsJsonObject("decoration"))) : Optional.empty(),
                node.has("allow_underwater") && node.get("allow_underwater").getAsBoolean(),
                node.has("replaces_on_fluid_contact") ? Optional.of(replacements(node.getAsJsonArray("replaces_on_fluid_contact"))) : Optional.empty());
            FissureConfig fissure = null;
            if (spec.kind.equals("fissure")) {
                int count = integer(node, "count", 5), fissureRadius = integer(node, "radius", 12);
                int minPieces = integer(node, "min_pieces", 10), maxPieces = integer(node, "max_pieces", 24), maxLength = integer(node, "max_piece_length", 6);
                if (count < 1 || fissureRadius < 1 || minPieces < 1 || maxPieces <= minPieces || maxLength < 1)
                    throw new IllegalArgumentException("Invalid fissure dimensions");
                var anchor = node.has("min_depth") ? VerticalAnchor.CODEC.parse(JsonOps.INSTANCE, node.get("min_depth")).getOrThrow() : VerticalAnchor.aboveBottom(16);
                var wall = node.has("wall_state") ? Optional.of(GeologyVein.blockState(node.get("wall_state"))) : Optional.<BlockState>empty();
                fissure = new FissureConfig(config.fluidState(), count, fissureRadius, minPieces, maxPieces, maxLength, anchor, wall, config.decoration());
            }
            ClimatePlacement climate = null; boolean fuzzy = false;
            if (spec.climate.isPresent()) {
                final JsonObject value = spec.climate.get().convert(JsonOps.INSTANCE).getValue().getAsJsonObject();
                final JsonObject wrapper = new JsonObject(); wrapper.add("climate", value);
                climate = Vegetation.climate(wrapper); fuzzy = value.has("fuzzy") && value.get("fuzzy").getAsBoolean();
            }
            return DataResult.success(new HydrothermalSpring(spec, config, fissure, climate, fuzzy));
        } catch (RuntimeException ex) { return DataResult.error(() -> "Invalid hydrothermal spring: " + ex.getMessage()); }
    }
    private static int integer(JsonObject node, String key, int fallback) { return node.has(key) ? node.get(key).getAsInt() : fallback; }
    private record SpringConfig(BlockState fluidState, int radius, Optional<Decoration> decoration, boolean allowUnderwater,
                                Optional<Map<Block, WeightedStates>> replacesOnFluidContact) {}
    private record FissureConfig(BlockState fluid, int count, int radius, int minPieces, int maxPieces, int maxPieceLength,
                                 VerticalAnchor minDepth, Optional<BlockState> wall, Optional<Decoration> decoration) {}
    private record Decoration(Map<Block, WeightedStates> states, int rarity, int radius, int count) {
        BlockState getState(BlockState state, RandomSource random) {
            final WeightedStates weighted = states.get(state.getBlock()); return weighted == null ? null : weighted.get(random);
        }
    }
    private static Decoration decoration(JsonObject node) {
        int rarity = integer(node, "rarity", 0), radius = integer(node, "radius", 0), count = integer(node, "count", 0);
        if (rarity < 1 || radius < 1 || count < 1) throw new IllegalArgumentException("Invalid fissure decoration");
        return new Decoration(replacements(node.getAsJsonArray("blocks")), rarity, radius, count);
    }
    private static Map<Block, WeightedStates> replacements(JsonArray entries) {
        final Map<Block, WeightedStates> result = new HashMap<>();
        for (JsonElement element : entries) {
            final JsonObject rule = element.getAsJsonObject(); final WeightedStates states = new WeightedStates(rule.getAsJsonArray("with"));
            for (JsonElement key : rule.getAsJsonArray("replace"))
                result.put(GeologyVein.blockState(key).getBlock(), states);
        }
        return result;
    }
    private static final class WeightedStates {
        final List<BlockState> states = new ArrayList<>(); final List<Double> cumulative = new ArrayList<>(); double total;
        WeightedStates(JsonArray entries) {
            if (entries == null || entries.isEmpty()) throw new IllegalArgumentException("Empty replacements");
            for (JsonElement el : entries) {
                JsonObject item = el.getAsJsonObject(); double weight = item.has("weight") ? item.get("weight").getAsDouble() : 1d;
                if (!Double.isFinite(weight) || weight < 0) throw new IllegalArgumentException("Invalid weight");
                if (entries.size() == 1 || weight > 0) { states.add(GeologyVein.blockState(item.get("block"))); total += weight; cumulative.add(total); }
            }
            if (states.isEmpty()) throw new IllegalArgumentException("No positive weights");
        }
        BlockState get(RandomSource random) {
            double value = random.nextDouble() * total;
            for (int i = 0; i < states.size() - 1; i++) if (value < cumulative.get(i)) return states.get(i);
            return states.get(states.size() - 1);
        }
    }
    private static <K,V> V randomValue(Map<K,V> map, RandomSource random) {
        if (map.isEmpty()) throw new IllegalArgumentException("Empty replacements");
        int n = random.nextInt(map.size()); var iterator = map.values().iterator(); while (n-- > 0) iterator.next(); return iterator.next();
    }
    private static <T> List<T> uniqueRandomSample(List<T> list, int n, RandomSource random) {
        int length = list.size(); if (length < n) throw new IllegalArgumentException("sample too large");
        for (int i = length - 1; i >= length - n; --i) Collections.swap(list, i, random.nextInt(i + 1));
        return list.subList(length - n, length);
    }
    private static void setBlock(WorldGenLevel level, BlockPos pos, BlockState state) { level.setBlock(pos, state, 3); }
    @Override public boolean place(WorldGenLevel level, ChunkGenerator base, RandomSource random, BlockPos pos) {
        if (!(base instanceof TFCChunkGenerator generator)) return false;
        if (climate != null && !new Vegetation.Site(level, pos, generator.getSeaLevel()).at(pos).allows(climate, fuzzy, random)) return false;
        return fissure == null ? placeSpring(level, generator, random, pos, config) : placeStandaloneFissure(level, generator, random, pos, fissure);
    }
    private boolean placeStandaloneFissure(WorldGenLevel level, TFCChunkGenerator generator, RandomSource random, BlockPos pos, FissureConfig config) {
        final BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();
        final int placeCount = 1 + random.nextInt(config.count());
        final int minY = Math.max(level.getMinY(), generator.getMinY());
        final int height = Math.min(level.getHeight(), generator.getGenDepth());
        final int minDepth = config.minDepth().resolveY(new VerticalAnchor.Context(minY, height, generator.getSeaLevel()));
        final BlockState insideState = config.wall().orElseGet(() -> {
            final GeologyRegion region = generator.region(level.getSeed());
            final int y = generator.getMinY() + 1;
            final int surface = GeneratedChunkData.surfaceHeight(level.getChunk(pos), pos.getX(), pos.getZ()).orElse(64);
            return region.layers.column(region, pos.getX(), pos.getZ(), surface, y, y)[0].raw();
        });
        for (int i = 0; i < placeCount; i++) {
            mutablePos.setWithOffset(pos, random.nextInt(config.radius()) - random.nextInt(config.radius()), 0,
                random.nextInt(config.radius()) - random.nextInt(config.radius()));
            mutablePos.setY(level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, mutablePos.getX(), mutablePos.getZ()));
            placeFissure(level, mutablePos.immutable(), pos, mutablePos, random, config.fluid(), insideState,
                config.minPieces(), config.maxPieces(), config.maxPieceLength(), minDepth, config.radius(), config.decoration().orElse(null));
        }
        return true;
    }
    private boolean placeSpring(WorldGenLevel level, TFCChunkGenerator generator, RandomSource random, BlockPos pos, SpringConfig config) {
        final Metaballs2D noise = Metaballs2D.simple(new XoroshiroRandomSource(random.nextLong(), random.nextLong()), config.radius());
        final BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();
        final GeologyRegion region = generator.region(level.getSeed());
        final int surface = GeneratedChunkData.surfaceHeight(level.getChunk(pos), pos.getX(), pos.getZ()).orElse(64);
        final GeologyLayers.Rock rock = region.layers.column(region, pos.getX(), pos.getZ(), surface, 0, 0)[0];
        final Block rawBlock = rock.hardened().getBlock();
        final BlockState rockState = rock.hardened();
        final BlockState gravelState = rock.gravel();
        final Fluid fluid = config.fluidState().getFluidState().getType();

        final boolean useFilledEmptyCheck = config.fluidState().isAir();
        final Set<BlockPos> filledEmptyPositions = new HashSet<>(); // Only used if the fill state is air - prevents positions from being 'filled' with air and affecting the shape of the spring
        final List<BlockPos> fissureStartPositions = new ArrayList<>();
        final Optional<Map<Block, WeightedStates>> replacers = config.replacesOnFluidContact();
        final WeightedStates magma = replacers.map(map -> map.getOrDefault(rawBlock, randomValue(map, random))).orElse(null);

        boolean touchedWater = false;

        for (int x = -config.radius(); x <= config.radius(); x++)
        {
            for (int z = -config.radius(); z <= config.radius(); z++)
            {
                final int localX = pos.getX() + x;
                final int localZ = pos.getZ() + z;
                int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, localX, localZ) - 1;

                // Disallow underwater locations
                if ((!config.allowUnderwater() && y <= generator.getSeaLevel()) || !noise.inside(x, z))
                {
                    continue;
                }

                mutablePos.set(localX, y, localZ);

                // If attempting to place on sea ice, either disallow placement if underwater locations are not allowable, or move the y downwards
                if (level.getBlockState(mutablePos).is(COLD_OCEAN))
                {
                    if (config.allowUnderwater())
                    {
                        mutablePos.setY(50);
                        while (StoneFalling.isAirOrEmptyFluid(level.getBlockState(mutablePos)))
                        {
                            mutablePos.move(Direction.DOWN);
                        }
                        y = mutablePos.getY();
                    }
                    else
                    {
                        continue;
                    }
                }

                mutablePos.move(Direction.UP);
                final BlockState stateAbove = level.getBlockState(mutablePos);
                if (!isEmptyBlock(config, stateAbove))
                {
                    if (stateAbove.canBeReplaced())
                    {
                        setBlock(level, mutablePos, stateAbove.getFluidState().createLegacyBlock());
                        mutablePos.move(0, 1, 0);
                        level.scheduleTick(mutablePos, level.getBlockState(mutablePos).getBlock(), 1);
                    }
                    else
                    {
                        continue; // Solid, non-replaceable block above. So don't replace with hot spring blocks
                    }
                }

                boolean edge = false;

                // Similar to for loop below, except water above the position also matters
                if (level.getBlockState(mutablePos.set(localX, y, localZ).move(Direction.UP)).liquid())
                {
                    touchedWater = true;
                }

                for (Direction direction : Direction.Plane.HORIZONTAL)
                {
                    mutablePos.set(localX, y, localZ).move(direction);
                    final BlockState stateAt = level.getBlockState(mutablePos);
                    if (stateAt.liquid())
                    {
                        touchedWater = true;
                    }
                    if (isEmptyBlock(config, stateAt) && (!useFilledEmptyCheck || !filledEmptyPositions.contains(mutablePos)))
                    {
                        edge = true;
                        break;
                    }
                }

                // surface depth is deeper near the center of the hot spring
                // Range: [0.3, 1.0]
                final float centerFactor = 1 - 0.7f * Math.clamp(2 * (x * x + z * z) / (float) (config.radius() * config.radius()), 0, 1);
                final int surfaceDepth = (int) ((8 + random.nextInt(3)) * centerFactor);
                if (edge)
                {
                    final int startY = random.nextInt(12) == 0 ? -1 : 0; // Creates holes which allow the water to flow, rarely
                    if (startY == -1)
                    {
                        mutablePos.set(localX, y, localZ);
                        setBlock(level, mutablePos, Blocks.AIR.defaultBlockState());
                    }
                }
                else
                {
                    mutablePos.set(localX, y, localZ);
                    final BlockPos posAt = mutablePos.immutable();
                    fissureStartPositions.add(posAt);

                    // if we are touching water and allow water, use magma, else place the fluid
                    final BlockState toPlace = touchedWater && config.allowUnderwater() && magma != null ? magma.get(random) : config.fluidState();
                    setBlock(level, mutablePos, toPlace);
                    if (fluid != Fluids.EMPTY)
                    {
                        level.scheduleTick(mutablePos, fluid, 0);
                    }
                    if (touchedWater)
                    {
                        level.scheduleTick(mutablePos, toPlace.getBlock(), 20); // activates magma blocks, fixes floating lava
                    }
                    if (useFilledEmptyCheck)
                    {
                        filledEmptyPositions.add(posAt);
                    }

                    mutablePos.set(localX, y - 1, localZ);
                    setFissureBaseBlock(config, level, mutablePos, gravelState);
                }

                for (int dy = edge ? 0 : -2; dy >= -surfaceDepth; dy--)
                {
                    mutablePos.set(localX, y + dy, localZ);
                    if (!setFissureBaseBlock(config, level, mutablePos, rockState))
                    {
                        break;
                    }
                }
            }
        }

        if (fissureStartPositions.isEmpty())
        {
            return false;
        }

        final int fissureStarts = 1 + random.nextInt(1 + random.nextInt(Math.clamp(fissureStartPositions.size(), 1, 7)));
        final List<BlockPos> selected = uniqueRandomSample(fissureStartPositions, fissureStarts, random);
        for (BlockPos start : selected)
        {
            placeFissure(level, start, pos, mutablePos, random, config.fluidState(), rockState, 10, 22, 6, 16, 12, config.decoration().orElse(null));
        }

        return true;
    }

    private boolean setFissureBaseBlock(SpringConfig config, WorldGenLevel level, BlockPos pos, BlockState state)
    {
        final BlockState stateAt = level.getBlockState(pos);
        if (isEmptyBlock(config, stateAt))
        {
            return false;
        }
        level.setBlock(pos, state, 2);
        return true;
    }

    private static boolean isEmptyBlock(SpringConfig config, BlockState state)
    {
        return config.allowUnderwater() ? StoneFalling.isAirOrEmptyFluid(state) : state.isAir();
    }
    public static void placeFissure(WorldGenLevel level, BlockPos startPos, BlockPos centerPos, BlockPos.MutableBlockPos mutablePos, RandomSource random, BlockState insideState, BlockState wallState, int minPieces, int maxPieces, int maxPieceLength, int minDepth, int radius, Decoration decoration)
    {
        // Carve a fissure down from this position, by carving a series of tubes straight down
        final int pieces = minPieces + random.nextInt(maxPieces - minPieces);

        BlockPos topPos = startPos.immutable();
        for (int i = 0; i < pieces; i++)
        {
            // Tube
            final int pieceDepth = 1 + random.nextInt(maxPieceLength);
            for (int dy = 1; dy <= pieceDepth; dy++)
            {
                // Cut off before running into rivers
                if (level.getBlockState(mutablePos.setWithOffset(topPos, 0, -dy - 2, 0)).isAir())
                {
                    return;
                }

                level.setBlock(mutablePos.setWithOffset(topPos, 0, -dy, 0), insideState, 2);
                level.setBlock(mutablePos.setWithOffset(topPos, -1, -dy, 0), wallState, 2);
                level.setBlock(mutablePos.setWithOffset(topPos, 1, -dy, 0), wallState, 2);
                level.setBlock(mutablePos.setWithOffset(topPos, 0, -dy, -1), wallState, 2);
                level.setBlock(mutablePos.setWithOffset(topPos, 0, -dy, 1), wallState, 2);

                if (decoration != null)
                {
                    // At each step, place count / rarity blocks (average) within radius, and +/- 2 blocks vertically
                    for (int j = 0; j < decoration.count(); j++)
                    {
                        if (random.nextInt(decoration.rarity()) == 0)
                        {
                            mutablePos.setWithOffset(topPos, random.nextInt(decoration.radius()) - random.nextInt(decoration.radius()), random.nextInt(3) - random.nextInt(3) - dy, random.nextInt(decoration.radius()) - random.nextInt(decoration.radius()));
                            final BlockState stoneState = level.getBlockState(mutablePos);
                            final BlockState decorationState = decoration.getState(stoneState, random);
                            if (decorationState != null)
                            {
                                level.setBlock(mutablePos, decorationState, 2);
                            }
                        }
                    }
                }
            }

            // Branch
            // topPos is now above the branch, ready for the next tube
            final Direction branchDirection = randomBoundedDirection(random, centerPos, topPos, radius);
            topPos = mutablePos.setWithOffset(topPos, 0, -pieceDepth, 0).move(branchDirection).immutable();

            // Place the joining pieces
            level.setBlock(mutablePos.set(topPos), insideState, 2);
            level.setBlock(mutablePos.setWithOffset(topPos, 0, 1, 0), wallState, 2);
            for (Direction direction : Direction.Plane.HORIZONTAL)
            {
                if (direction != branchDirection.getOpposite()) // Fill all sides except the one we came from
                {
                    level.setBlock(mutablePos.setWithOffset(topPos, direction), wallState, 2);
                }
            }

            if (topPos.getY() < minDepth)
            {
                break;
            }
        }
    }

    private static Direction randomBoundedDirection(RandomSource random, BlockPos center, BlockPos target, int radius)
    {
        // Adjust the branch to stay within a bounded region
        final Direction direction = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        final int distX = target.getX() - center.getX(), distZ = target.getZ() - center.getZ();
        // Adjust the branch to stay within a bounded region
        switch (direction)
        {
            case EAST:
                if (distX > radius)
                {
                    return Direction.WEST;
                }
                return direction;
            case WEST:
                if (distX < -radius)
                {
                    return Direction.EAST;
                }
                return direction;
            case NORTH:
                if (distZ < -radius)
                {
                    return Direction.SOUTH;
                }
                return direction;
            case SOUTH:
                if (distZ > radius)
                {
                    return Direction.NORTH;
                }
                return direction;
            default:
                return direction;
        }
    }

}
