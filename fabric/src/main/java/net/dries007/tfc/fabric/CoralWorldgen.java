/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.stream.Stream;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.dries007.tfc.fabric.world.Seed;
import net.dries007.tfc.fabric.world.biome.TFCBiomes;
import net.dries007.tfc.fabric.world.volcano.CenteredFeatureNoise;

/** Source coral features, their placed-feature ordering, and the original biome-info simplex noise. */
final class CoralWorldgen
{
    private static final TagKey<Block> CORALS = TagKey.create(Registries.BLOCK, LFC.id("salt_water_corals"));
    private static final TagKey<Block> WALL_CORALS = TagKey.create(Registries.BLOCK, LFC.id("salt_water_wall_corals"));
    private static final LegacyNoise NOISE = new LegacyNoise();

    static boolean place(String group, Vegetation.Site site, RandomSource random, JsonObject pass)
    {
        final var placements = pass.getAsJsonArray("placement");
        final JsonObject climate = placements.get(0).getAsJsonObject();
        final JsonObject wrapper = new JsonObject(); wrapper.add("climate", climate);
        if (!site.at(site.origin).allows(Vegetation.climate(wrapper), climate.has("fuzzy") && climate.get("fuzzy").getAsBoolean(), random)) return false;
        final JsonObject noise = placements.get(1).getAsJsonObject();
        final double factor = noise.get("noise_factor").getAsDouble();
        final int count = (int) Math.ceil((NOISE.sample(site.origin.getX() / factor, site.origin.getZ() / factor)
            + noise.get("noise_offset").getAsDouble()) * noise.get("noise_to_count_ratio").getAsInt());
        final boolean atoll = group.startsWith("coral_pass/atoll_");
        final var sampler = atoll ? CenteredFeatureNoise.atolls(Seed.unsafeOf(site.level.getSeed())) : null;
        boolean placed = false;
        for (int i = 0; i < count; i++)
        {
            int x = site.origin.getX() + random.nextInt(16), z = site.origin.getZ() + random.nextInt(16);
            BlockPos pos = new BlockPos(x, site.level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z), z);
            if (atoll)
            {
                final var extension = site.level.getBiome(pos).unwrapKey().map(key -> TFCBiomes.extensions().getValue(key.identifier())).orElse(null);
                if (extension == null || !sampler.isValidBiome(extension)) continue;
                final float easing = sampler.calculateEasing(pos, extension);
                final JsonObject bounds = placements.get(4).getAsJsonObject();
                if (!(easing > bounds.get("min_easing").getAsFloat() && easing < bounds.get("max_easing").getAsFloat())) continue;
            }
            final var holder = site.level.registryAccess().lookupOrThrow(Registries.BLOCK).getRandomElementOf(BlockTags.CORAL_BLOCKS, random);
            if (holder.isEmpty()) continue;
            final BlockState coral = holder.get().value().defaultBlockState();
            if (group.endsWith("coral_tree")) placed |= tree(site.level, random, pos, coral);
            else if (group.endsWith("coral_mushroom")) placed |= mushroom(site.level, random, pos, coral);
            else if (group.endsWith("coral_claw")) placed |= claw(site.level, random, pos, coral);
            else throw new IllegalArgumentException("Unsupported coral feature " + group);
        }
        return placed;
    }

    /** One coral of the named shape. */
    static boolean place(String shape, WorldGenLevel level, RandomSource random, BlockPos pos, BlockState coral)
    {
        return switch (shape)
        {
            case "coral_tree" -> tree(level, random, pos, coral);
            case "coral_mushroom" -> mushroom(level, random, pos, coral);
            case "coral_claw" -> claw(level, random, pos, coral);
            default -> throw new IllegalArgumentException(shape);
        };
    }

    private static boolean coral(WorldGenLevel level, RandomSource random, BlockPos pos, BlockState coral)
    {
        final BlockPos above = pos.above();
        final BlockState existing = level.getBlockState(pos);
        if (!(existing.is(RiverWater.SALT_BLOCK) || existing.is(BlockTags.CORALS)) || !level.getBlockState(above).is(RiverWater.SALT_BLOCK)) return false;
        level.setBlock(pos, coral, 3);
        if (random.nextFloat() < .25f)
            level.registryAccess().lookupOrThrow(Registries.BLOCK).getRandomElementOf(CORALS, random).ifPresent(holder ->
                level.setBlock(above, holder.value().defaultBlockState().setValue(CoralPlants.FLUID, GroundFluidBlock.Content.SALT_WATER), 2));
        else if (random.nextFloat() < .05f)
            level.setBlock(above, LFC.block("sea_pickle").defaultBlockState().setValue(CoralPlants.FLUID, GroundFluidBlock.Content.SALT_WATER)
                .setValue(BlockStateProperties.PICKLES, random.nextInt(4) + 1), 2);
        for (Direction direction : Direction.Plane.HORIZONTAL)
            if (random.nextFloat() < .2f)
            {
                final BlockPos adjacent = pos.relative(direction);
                if (level.getBlockState(adjacent).is(RiverWater.SALT_BLOCK))
                    level.registryAccess().lookupOrThrow(Registries.BLOCK).getRandomElementOf(WALL_CORALS, random).ifPresent(holder -> {
                        BlockState wall = holder.value().defaultBlockState();
                        if (wall.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) wall = wall.setValue(BlockStateProperties.HORIZONTAL_FACING, direction);
                        level.setBlock(adjacent, wall.setValue(CoralPlants.FLUID, GroundFluidBlock.Content.SALT_WATER), 2);
                    });
            }
        return true;
    }

    private static boolean tree(WorldGenLevel level, RandomSource random, BlockPos origin, BlockState state)
    {
        final BlockPos.MutableBlockPos cursor = origin.mutable();
        final int trunk = random.nextInt(3) + 1;
        for (int i = 0; i < trunk; i++) { if (!coral(level, random, cursor, state)) return true; cursor.move(Direction.UP); }
        final BlockPos top = cursor.immutable();
        final int branches = random.nextInt(3) + 2;
        final List<Direction> directions = Direction.Plane.HORIZONTAL.shuffledCopy(random);
        for (Direction direction : directions.subList(0, branches))
        {
            cursor.set(top).move(direction);
            int height = random.nextInt(5) + 2, sinceTurn = 0;
            for (int y = 0; y < height && coral(level, random, cursor, state); y++)
            {
                sinceTurn++; cursor.move(Direction.UP);
                if (y == 0 || sinceTurn >= 2 && random.nextFloat() < .25f) { cursor.move(direction); sinceTurn = 0; }
            }
        }
        return true;
    }

    private static boolean mushroom(WorldGenLevel level, RandomSource random, BlockPos origin, BlockState state)
    {
        int height = random.nextInt(3) + 3, width = random.nextInt(3) + 3, depth = random.nextInt(3) + 3, down = random.nextInt(3) + 1;
        final BlockPos.MutableBlockPos cursor = origin.mutable();
        for (int x = 0; x <= width; x++) for (int y = 0; y <= height; y++) for (int z = 0; z <= depth; z++)
        {
            cursor.set(origin.getX() + x, origin.getY() + y - down, origin.getZ() + z);
            if ((x != 0 && x != width || y != 0 && y != height) && (z != 0 && z != depth || y != 0 && y != height)
                && (x != 0 && x != width || z != 0 && z != depth)
                && (x == 0 || x == width || y == 0 || y == height || z == 0 || z == depth) && !(random.nextFloat() < .1f))
                coral(level, random, cursor, state);
        }
        return true;
    }

    private static boolean claw(WorldGenLevel level, RandomSource random, BlockPos origin, BlockState state)
    {
        if (!coral(level, random, origin, state)) return false;
        final Direction direction = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        final int branches = random.nextInt(2) + 2;
        final List<Direction> directions = Util.toShuffledList(Stream.of(direction, direction.getClockWise(), direction.getCounterClockWise()), random);
        for (Direction side : directions.subList(0, branches))
        {
            final BlockPos.MutableBlockPos cursor = origin.mutable();
            final int length = random.nextInt(2) + 1;
            cursor.move(side);
            final int upperLength; final Direction initial;
            if (side == direction) { initial = direction; upperLength = random.nextInt(3) + 2; }
            else { cursor.move(Direction.UP); initial = Util.getRandom(new Direction[]{side, Direction.UP}, random); upperLength = random.nextInt(3) + 3; }
            for (int i = 0; i < length && coral(level, random, cursor, state); i++) cursor.move(initial);
            cursor.move(initial.getOpposite()).move(Direction.UP);
            for (int i = 0; i < upperLength; i++)
            {
                cursor.move(direction);
                if (!coral(level, random, cursor, state)) break;
                if (random.nextFloat() < .25f) cursor.move(Direction.UP);
            }
        }
        return true;
    }

    private static final class LegacyNoise
    {
        private static final int[][] GRAD = {{1,1},{-1,1},{1,-1},{-1,-1},{1,0},{-1,0},{1,0},{-1,0},{0,1},{0,-1},{0,1},{0,-1}};
        private static final double F = .5 * (Math.sqrt(3) - 1), G = (3 - Math.sqrt(3)) / 6;
        private final int[] p = new int[256];
        LegacyNoise()
        {
            RandomSource random = new LegacyRandomSource(2345L);
            random.nextDouble(); random.nextDouble(); random.nextDouble();
            for (int i = 0; i < 256; i++) p[i] = i;
            for (int i = 0; i < 256; i++) { int j = i + random.nextInt(256 - i), t = p[i]; p[i] = p[j]; p[j] = t; }
        }
        private int p(int index) { return p[index & 255]; }
        private double corner(int gradient, double x, double y)
        { double n = .5 - x*x - y*y; if (n < 0) return 0; n *= n; return n*n * (GRAD[gradient][0]*x + GRAD[gradient][1]*y); }
        double sample(double x, double y)
        {
            final double skew = (x + y) * F; final int i = Mth.floor(x + skew), j = Mth.floor(y + skew);
            final double unskew = (i + j) * G, a = x - (i - unskew), b = y - (j - unskew);
            final int ix = a > b ? 1 : 0, iz = a > b ? 0 : 1;
            final double c = a - ix + G, d = b - iz + G, e = a - 1 + 2*G, f = b - 1 + 2*G;
            return 70 * (corner(p(i + p(j)) % 12, a, b) + corner(p(i + ix + p(j + iz)) % 12, c, d)
                + corner(p(i + 1 + p(j + 1)) % 12, e, f));
        }
    }
}
