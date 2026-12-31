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
        final MapColor color = switch (metal)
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
        final float resistance = switch (metal)
        {
            case "bronze", "brass" -> 0.7f;
            case "silver", "sterling_silver" -> 0.95f;
            case "steel" -> 0.9f;
            default -> 0f;
        };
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
                    AGES.put(current[j], i);
                    if (previous != null) OxidizableBlocksRegistry.registerNextStage(previous[j], current[j]);
                }
                previous = current;
            }
        }
    }

    private static Properties properties(Properties p, MapColor color, boolean ages)
    {
        if (ages) p.randomTicks();
        return p.mapColor(color).instrument(NoteBlockInstrument.IRON_XYLOPHONE).requiresCorrectToolForDrops()
            .strength(5, 6).sound(BlockSoundSets.METAL);
    }

    private static void weather(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, float resistance)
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

        // Use the biome and calendar until the full TFC climate and wind fields are available.
        final var biome = level.getBiome(pos).value();
        final float temperature = 20 * biome.getBaseTemperature() + CalendarSystem.now(level).monthlyTemperature(pos.getZ());
        final float climate = biome.hasPrecipitation() ? Math.min(1, Math.abs(temperature) / 40) : 0;
        final float weather = level.isRainingAt(pos) ? level.getRainLevel(1) : 0;
        return neighbor * Math.max(drip, (climate + 0.2f) * 0.6f + (weather + 0.2f) * 0.4f);
    }
}
