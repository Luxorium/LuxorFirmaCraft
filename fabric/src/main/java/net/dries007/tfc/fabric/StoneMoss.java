/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;

final class StoneMoss
{
    private static final Map<Block, Block> VARIANTS = new IdentityHashMap<>();

    static void register(String path, UnaryOperator<Properties> base, UnaryOperator<Properties> trim)
    {
        final String mossy = path.replace("rock/", "rock/mossy_");
        final Block block = LFC.block(mossy, p -> LFC.block(path) instanceof StoneSlide ? new StoneSlide(base.apply(p).randomTicks())
        {
            @Override
            protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
            {
                spread(level, pos, random);
            }
        } : new Block(base.apply(p).randomTicks())
        {
            @Override
            protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
            {
                spread(level, pos, random);
            }
        });
        VARIANTS.put(LFC.block(path), block);
        VARIANTS.put(LFC.block(path + "_slab"), LFC.block(mossy + "_slab", p -> new SlabBlock(trim.apply(p).randomTicks())
        {
            @Override
            protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
            {
                spread(level, pos, random);
            }
        }));
        VARIANTS.put(LFC.block(path + "_stairs"), LFC.block(mossy + "_stairs", p -> new StairBlock(block.defaultBlockState(), trim.apply(p).randomTicks())
        {
            @Override
            protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
            {
                spread(level, pos, random);
            }
        }));
        VARIANTS.put(LFC.block(path + "_wall"), LFC.block(mossy + "_wall", p -> new WallBlock(trim.apply(p).randomTicks())
        {
            @Override
            protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
            {
                spread(level, pos, random);
            }
        }));
    }

    private static void spread(ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!StoneConfig.get().mossSpreading() || !level.hasChunksAt(pos.offset(-5, -5, -5), pos.offset(5, 5, 5)) || random.nextInt(StoneConfig.get().mossSpreadRate()) != 0)
        {
            return;
        }
        final BlockPos target = pos.offset(random.nextInt(4) - random.nextInt(4), random.nextInt(4) - random.nextInt(4), random.nextInt(4) - random.nextInt(4));
        if (!level.isLoaded(target))
        {
            return;
        }
        convert(level, target, true);
    }

    static boolean convert(ServerLevel level, BlockPos target, boolean needsWater)
    {
        if (!level.isInsideBuildHeight(target) || !level.isLoaded(target)) return false;
        final BlockState state = level.getBlockState(target);
        final Block variant = VARIANTS.get(state.getBlock());
        if (variant != null && (!needsWater || hasWater(state, level, target)))
        {
            level.setBlock(target, variant.withPropertiesOf(state), Block.UPDATE_ALL);
            return true;
        }
        return false;
    }

    private static boolean hasWater(BlockState state, ServerLevel level, BlockPos pos)
    {
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && !(state.getBlock() instanceof SlabBlock && state.getValue(SlabBlock.TYPE) == SlabType.DOUBLE))
        {
            return state.getValue(BlockStateProperties.WATERLOGGED);
        }
        for (Direction direction : Direction.values())
        {
            final BlockPos neighbor = pos.relative(direction);
            if (level.isLoaded(neighbor) && level.isWaterAt(neighbor))
            {
                return true;
            }
        }
        return false;
    }
}
