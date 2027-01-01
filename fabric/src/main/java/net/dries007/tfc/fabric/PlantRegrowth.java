/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.time.Month;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldgenRandom;

/** Source plant spread and spring frost-heave behavior. */
final class PlantRegrowth
{
    private static final TagKey<Block> REGROWING = TagKey.create(Registries.BLOCK, LFC.id("natural_regrowing_plants"));

    static Month month(ServerLevel level, BlockPos pos)
    {
        final GeologyRegion region = Geology.region(level);
        final float scale = region.settings == null ? CalendarDate.TEMPERATURE_SCALE : region.settings.temperatureScale();
        final Month month = CalendarSystem.now(level).month();
        return ForestPlacement.getInNorthernHemisphere(pos.getZ(), scale) ? month : month.plus(6);
    }

    static boolean canSpread(ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (random.nextFloat() >= TFCConfig.SERVER.plantSpreadChance.get()) return false;
        final Month month = month(level, pos);
        return month != Month.DECEMBER && month != Month.JANUARY && month != Month.FEBRUARY;
    }

    static boolean replaceable(BlockState state) { return state.isAir() || state.getBlock() instanceof CropDead; }

    static BlockPos spreadSelf(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, int range, int radius, int maxPlants)
    {
        BlockPos target = pos.offset(random.nextInt(2 * range + 1) - range, 0, random.nextInt(2 * range + 1) - range);
        if (target.equals(pos)) target = pos.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random));
        if (!replaceable(level.getBlockState(target)) || !level.getFluidState(target).isEmpty() || !state.canSurvive(level, target)) return null;
        return densityAllows(level, target, radius, maxPlants) ? target : null;
    }

    static BlockPos spreadSubmerged(BlockState state, ServerLevel level, BlockPos pos, RandomSource random,
                                    EnumProperty<GroundFluidBlock.Content> fluid)
    {
        BlockPos target = pos.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2);
        if (target.equals(pos)) target = pos.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random));
        final BlockState current = level.getBlockState(target);
        final var source = current.getFluidState();
        final var content = GroundFluidBlock.Content.of(source);
        if (source.isEmpty() || content == null || !content.fresh()
            || current.getBlock() != source.getType().defaultFluidState().createLegacyBlock().getBlock()
            || !state.setValue(fluid, content).canSurvive(level, target)) return null;
        return densityAllows(level, target, 2, 4) ? target : null;
    }

    static boolean densityAllows(ServerLevel level, BlockPos target, int radius, int maxPlants)
    {
        int plants = 0;
        final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++)
        {
            cursor.setWithOffset(target, x, 0, z);
            if (!level.isLoaded(cursor)) return false;
            if (level.getBlockState(cursor).is(REGROWING) && plants++ > maxPlants + 1) return false;
        }
        return true;
    }

    static void spreadFloating(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!canSpread(level, pos, random)) return;
        final BlockPos target = spreadSelf(state, level, pos, random, 1, 2, 1);
        if (target != null && level.getFluidState(target.below(5)).isEmpty() && !level.getBlockState(target.below()).is(RiverWater.RIVER_BLOCK))
            level.setBlockAndUpdate(target, state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AGE_3, 0));
    }

    static void placeRisingRock(ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (random.nextFloat() > TFCConfig.SERVER.grassSpawningRocksChance.get()) return;
        final Month month = month(level, pos);
        if (month != Month.MARCH && month != Month.APRIL && month != Month.MAY) return;
        final float average = ClimateModels.get(level).averageTemperature(level, pos);
        if (average > 8f || !level.hasChunksAt(pos.offset(-2,-2,-2), pos.offset(2,2,2))) return;
        for (var player : level.players()) if (player.distanceToSqr(pos.getX(), pos.getY(), pos.getZ()) < 400d) return;
        final ChunkPos chunk = ChunkPos.containing(pos);
        if (WorldgenRandom.seedSlimeChunk(chunk.x(), chunk.z(), level.getSeed(), 6942069420L).nextInt(5) != 0) return;
        final BlockState current = level.getBlockState(pos);
        final BlockState next;
        if (current.isAir())
        {
            final GeologyRegion region = Geology.region(level);
            final int top = GeneratedChunkData.surfaceHeight(level.getChunk(pos), pos.getX(), pos.getZ())
                .orElseGet(() -> level.getHeight(Heightmap.Types.OCEAN_FLOOR, pos.getX(), pos.getZ()));
            final GeologyLayers.Rock rock = region.layers.column(region, pos.getX(), pos.getZ(), top, pos.getY(), pos.getY())[0];
            next = rock.loose();
            if (next == null || !next.canSurvive(level, pos)) return;
        }
        else if (current.getBlock() instanceof StoneLoose && current.getValue(StoneLoose.COUNT) < 3)
            next = current.cycle(StoneLoose.COUNT);
        else return;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
            if ((x != 0 || z != 0) && level.getBlockState(pos.offset(x,0,z)).getBlock() instanceof StoneLoose) return;
        level.setBlockAndUpdate(pos, next);
    }
}
