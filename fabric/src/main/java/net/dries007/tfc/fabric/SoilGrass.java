/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

final class SoilGrass extends StoneSlide
{
    private final java.util.function.Supplier<Block> dirt;
    private final boolean duff;
    private final String variant;

    SoilGrass(Properties properties, Block dirt, boolean duff, String variant)
    {
        this(properties, () -> dirt, duff, variant);
    }

    SoilGrass(Properties properties, java.util.function.Supplier<Block> dirt, boolean duff, String variant)
    {
        super(properties);
        this.dirt = dirt;
        this.duff = duff;
        this.variant = variant;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.NORTH, false).setValue(BlockStateProperties.EAST, false)
            .setValue(BlockStateProperties.SOUTH, false).setValue(BlockStateProperties.WEST, false).setValue(BlockStateProperties.SNOWY, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST, BlockStateProperties.SNOWY);
    }

    private BlockState connect(BlockState state, LevelReader level, BlockPos pos, Direction direction)
    {
        final BlockPos diagonal = pos.relative(direction).below();
        return level.hasChunkAt(diagonal) ? state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(direction), PeatGrass.isGrass(level.getBlockState(diagonal).getBlock())) : state;
    }

    private BlockState connectAll(BlockState state, LevelReader level, BlockPos pos)
    {
        for (Direction direction : Direction.Plane.HORIZONTAL) state = connect(state, level, pos, direction);
        return state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context)
    {
        final Level level = context.getLevel();
        final BlockPos pos = context.getClickedPos();
        return connectAll(defaultBlockState(), level, pos).setValue(BlockStateProperties.SNOWY, level.getBlockState(pos.above()).is(BlockTags.SNOW));
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction direction, BlockPos adjacent, BlockState neighbor, RandomSource random)
    {
        if (direction == Direction.UP) return state.setValue(BlockStateProperties.SNOWY, neighbor.is(BlockTags.SNOW));
        return direction.getAxis().isHorizontal() ? connect(state, level, pos, direction) : state;
    }

    private static void updateAboveNeighbors(Level level, BlockPos pos)
    {
        for (Direction direction : Direction.Plane.HORIZONTAL)
        {
            final BlockPos above = pos.relative(direction).above();
            if (!level.isLoaded(above)) continue;
            final Block block = level.getBlockState(above).getBlock();
            if (PeatGrass.isGrass(block)) level.scheduleTick(above, block, 1);
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved)
    {
        super.onPlace(state, level, pos, old, moved);
        if (old.getBlock() != this) updateAboveNeighbors(level, pos);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved)
    {
        updateAboveNeighbors(level, pos);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        super.tick(state, level, pos, random);
        final BlockState current = level.getBlockState(pos);
        if (current.getBlock() == this) level.setBlock(pos, connectAll(current, level, pos), Block.UPDATE_CLIENTS);
    }

    /** The dirt below a grass block, or null for any other block. */
    static BlockState dirtBelow(Block block) { return block instanceof SoilGrass grass ? grass.dirtState() : null; }

    BlockState dirtState()
    {
        return dirt.get().defaultBlockState();
    }

    private static boolean canGrow(LevelReader level, BlockPos pos)
    {
        final BlockState above = level.getBlockState(pos.above());
        if (above.is(BlockTags.SNOW)) return true;
        return above.getFluidState().getAmount() != 8
            && net.minecraft.world.level.lighting.LightEngine.getLightDampeningInto(level.getBlockState(pos), above, Direction.UP, above.getLightDampening()) < 15;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (!level.hasChunksAt(pos.offset(-3, -3, -3), pos.offset(3, 3, 3))) return;
        if (!canGrow(level, pos))
        {
            level.setBlockAndUpdate(pos, dirt.get().defaultBlockState());
            return;
        }
        if (!duff && level.getMaxLocalRawBrightness(pos.above()) >= 9) for (int i = 0; i < 4; i++)
        {
            final BlockPos target = pos.offset(random.nextInt(3) - 1, random.nextInt(5) - 3, random.nextInt(3) - 1);
            if (!level.isInsideBuildHeight(target) || !level.isLoaded(target)) continue;
            final Block grass = Soils.grassFor(level.getBlockState(target).getBlock());
            if (grass instanceof SoilGrass soil && canGrow(level, target) && level.getFluidState(target.above()).isEmpty())
            {
                level.setBlockAndUpdate(target, soil.connectAll(soil.defaultBlockState(), level, target));
            }
        }
        PlantRegrowth.placeRisingRock(level, pos.above(), random);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit)
    {
        return variant == null ? InteractionResult.TRY_WITH_EMPTY_HAND : SoilDirt.transform(stack, level, pos, player, hand, hit, variant, false);
    }

    private BlockState transform(BlockState state, java.util.function.UnaryOperator<Direction> transform)
    {
        BlockState result = state;
        for (Direction direction : Direction.Plane.HORIZONTAL)
        {
            final BooleanProperty from = PipeBlock.PROPERTY_BY_DIRECTION.get(direction);
            result = result.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(transform.apply(direction)), state.getValue(from));
        }
        return result;
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) { return transform(state, rotation::rotate); }
    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return transform(state, mirror::mirror); }
}
