/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.registry.OxidizableBlocksRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;

final class MetalBlocks
{
    private static final String[] STAGES = {"block", "exposed_block", "weathered_block", "oxidized_block"};
    private static final Map<Block, Integer> AGES = new IdentityHashMap<>();

    static void register(String metal, boolean weathering)
    {
        final MapColor color = color(metal);
        final float resistance = resistance(metal);
        Block[] previous = null;
        for (int i = 0; i < (weathering ? STAGES.length : 1); i++)
        {
            final String path = "metal/" + STAGES[i] + "/" + metal;
            final boolean ages = weathering && i < STAGES.length - 1;
            final Block base = LFC.block(path, p -> new Block(properties(p, color, ages))
            {
                @Override
                protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
                {
                    weather(state, level, pos, random, resistance);
                }
            });
            final Block slab = LFC.block(path + "_slab", p -> new SlabBlock(properties(p, color, ages))
            {
                @Override
                protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
                {
                    weather(state, level, pos, random, resistance);
                }
            });
            final Block stairs = LFC.block(path + "_stairs", p -> new StairBlock(base.defaultBlockState(), properties(p, color, ages))
            {
                @Override
                protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
                {
                    weather(state, level, pos, random, resistance);
                }
            });
            if (weathering)
            {
                final Block[] current = {base, slab, stairs};
                for (int j = 0; j < current.length; j++)
                {
                    track(current[j], i, previous == null ? null : previous[j]);
                }
                previous = current;
            }
        }
    }

    static MapColor color(String metal)
    {
        return switch (metal)
        {
            case "bismuth" -> MapColor.TERRACOTTA_GREEN;
            case "bismuth_bronze" -> MapColor.TERRACOTTA_BLUE;
            case "black_bronze" -> MapColor.TERRACOTTA_PINK;
            case "bronze" -> MapColor.TERRACOTTA_ORANGE;
            case "brass", "gold" -> MapColor.GOLD;
            case "copper" -> MapColor.COLOR_ORANGE;
            case "nickel" -> MapColor.STONE;
            case "rose_gold" -> MapColor.COLOR_PINK;
            case "wrought_iron" -> MapColor.METAL;
            case "cast_iron" -> MapColor.COLOR_BROWN;
            case "black_steel" -> MapColor.COLOR_BLACK;
            case "blue_steel" -> MapColor.COLOR_BLUE;
            case "red_steel" -> MapColor.COLOR_RED;
            default -> MapColor.COLOR_LIGHT_GRAY;
        };
    }

    static float resistance(String metal)
    {
        return switch (metal)
        {
            case "bronze", "brass" -> 0.7f;
            case "silver", "sterling_silver" -> 0.95f;
            case "steel" -> 0.9f;
            default -> 0f;
        };
    }

    static void track(Block block, int age, Block previous)
    {
        AGES.put(block, age);
        if (previous != null) OxidizableBlocksRegistry.registerNextStage(previous, block);
    }

    private static Properties properties(Properties p, MapColor color, boolean ages)
    {
        if (ages) p.randomTicks();
        return p.mapColor(color).instrument(NoteBlockInstrument.IRON_XYLOPHONE).requiresCorrectToolForDrops()
            .strength(5, 6).sound(BlockSoundSets.METAL);
    }

    static void weather(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, float resistance)
    {
        final int age = AGES.getOrDefault(state.getBlock(), 3);
        if (age == 3 || random.nextFloat() < 0.95f || random.nextFloat() > 1 - resistance) return;
        final float chance = random.nextFloat();
        final float factor = age == 0 ? 0.5f : 1;
        if (chance < factor * 0.05f || chance < factor * exposure(level, pos, age))
        {
            WeatheringCopper.getNext(state.getBlock()).ifPresent(next -> level.setBlockAndUpdate(pos, next.withPropertiesOf(state)));
        }
    }

    private static float exposure(ServerLevel level, BlockPos pos, int age)
    {
        int total = 0, older = 0;
        for (BlockPos nearby : BlockPos.withinManhattan(pos, 4))
        {
            if (!level.isLoaded(nearby)) continue;
            final Integer found = AGES.get(level.getBlockState(nearby).getBlock());
            if (found != null)
            {
                total++;
                if (found > age) older++;
            }
        }
        final float neighbor = age != 0 && older > total * 0.4f ? 0.00025f : 1;
        boolean sideOpen = false;
        for (Direction side : Direction.Plane.HORIZONTAL)
        {
            if (!AGES.containsKey(level.getBlockState(pos.relative(side)).getBlock())) sideOpen = true;
        }
        float drip = 0;
        boolean exposed = true;
        for (int i = 1; i <= 4; i++)
        {
            final BlockPos above = pos.above(i);
            final BlockState state = level.getBlockState(above);
            if (!state.getCollisionShape(level, above).isEmpty()) exposed = false;
            if (sideOpen && AGES.getOrDefault(state.getBlock(), -1) > age) drip += 0.2f;
            else sideOpen = false;
        }
        if (!exposed) return drip * neighbor;

        final float temperature = Math.clamp(SurvivalClimate.temperature(level, pos), -40f, 40f);
        final float rainfall = Math.clamp(ClimateModels.get(level).averageRainfall(level, pos), 0f, 500f) / 500f;
        final float climate = Math.abs(temperature) / 40f * rainfall;
        final float weather = (level.isRainingAt(pos) ? 1f : 0.5f) * windSpeed(level, pos);
        return neighbor * Math.max(drip, (climate + 0.2f) * 0.6f + (weather + 0.2f) * 0.4f);
    }

    private static float windSpeed(ServerLevel level, BlockPos pos)
    {
        if (!(ClimateModels.get(level) instanceof ClimateModels.Overworld))
        {
            final CalendarDate date = CalendarSystem.now(level);
            return ClimateModels.get(level).wind(level, pos, date.ticks(), date.daysInMonth()).length();
        }
        final int y = pos.getY();
        if (y < 57) return 0f;
        final long climateSeed = LinearCongruentialGenerator.next(level.getSeed(), 719283741234L);
        final RandomSource random = new XoroshiroRandomSource(
            LinearCongruentialGenerator.next(CalendarSystem.now(level).totalDays(), climateSeed), 129341623413L);
        float intensity = ((float) random.nextGaussian() * 0.3f + 0.45f) * (level.isRainingAt(pos) ? 0.35f : 0.25f);
        if (intensity > 0.23f) intensity = random.nextFloat() * 0.75f + 0.25f;
        intensity = Math.clamp(intensity + Math.clamp((y - 63f) / 128f, 0f, 1f) * 0.25f, 0f, 1f);
        final var predictable = TagKey.create(Registries.BIOME, LFC.id("has_predictable_winds"));
        return level.getBiome(pos).is(predictable) ? Math.max(intensity, 0.08f) : intensity;
    }
}
