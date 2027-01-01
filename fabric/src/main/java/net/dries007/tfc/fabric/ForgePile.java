/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class ForgePile extends Block
{
    static final IntegerProperty LAYERS = BlockStateProperties.LAYERS;
    ForgePile(Properties properties) { super(properties.strength(0.2f).sound(TFCSounds.CHARCOAL).pushReaction(PushReaction.POPPED)); registerDefaultState(defaultBlockState().setValue(LAYERS, 1)); }
    static void registerBreakHandler()
    {
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
            if (!(state.getBlock() instanceof ForgePile) || player.isCreative() || state.getValue(LAYERS) <= 1) return true;
            if (!level.isClientSide())
            {
                level.setBlock(pos, state.setValue(LAYERS, state.getValue(LAYERS) - 1), UPDATE_ALL);
                Block.popResource(level, pos, new ItemStack(Items.CHARCOAL));
            }
            return false;
        });
    }
    static boolean placeFromKey(ServerPlayer player, BlockHitResult hit)
    {
        final ItemStack held = player.getMainHandItem();
        if (!held.is(Items.CHARCOAL)) return false;
        final var level = player.level();
        final BlockPos clicked = hit.getBlockPos();
        BlockPos pos = clicked;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ForgePile) || state.getValue(LAYERS) == 8)
        {
            pos = clicked.relative(hit.getDirection());
            if (!level.hasChunkAt(pos)) return true;
            state = level.getBlockState(pos);
        }
        if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, hit.getDirection(), held)) return true;
        final BlockState next;
        if (state.getBlock() instanceof ForgePile && state.getValue(LAYERS) < 8)
            next = state.setValue(LAYERS, state.getValue(LAYERS) + 1);
        else if (state.canBeReplaced()) next = LFC.block("charcoal_pile").defaultBlockState();
        else return true;
        if (next.canSurvive(level, pos) && level.isUnobstructed(next, pos, CollisionContext.of(player)) && level.setBlock(pos, next, UPDATE_ALL))
            held.consume(1, player);
        return true;
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(LAYERS); }
    @Override protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos)
    {
        final BlockPos below = pos.below(); final BlockState support = level.getBlockState(below);
        return support.isFaceSturdy(level, below, Direction.UP) || support.getBlock() instanceof ForgePile && support.getValue(LAYERS) == 8;
    }
    @Override protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
        Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random)
    {
        // A pile on top of a smaller one falls into it
        if (direction == Direction.DOWN && level instanceof ServerLevel server && neighbor.getBlock() instanceof ForgePile && server.getBlockState(neighborPos) == neighbor)
        {
            final int here = state.getValue(LAYERS), under = neighbor.getValue(LAYERS);
            if (under < 8)
            {
                server.setBlock(neighborPos, neighbor.setValue(LAYERS, Math.min(8, here + under)), UPDATE_ALL);
                if (here + under > 8) return state.setValue(LAYERS, here + under - 8);
                server.destroyBlock(pos, false);
                return Blocks.AIR.defaultBlockState();
            }
        }
        return direction == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }
    @Override public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) { return new ItemStack(Items.CHARCOAL); }
    @Override protected boolean isPathfindable(BlockState state, PathComputationType type) { return type == PathComputationType.LAND && state.getValue(LAYERS) < 5; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    { return box(0, 0, 0, 16, state.getValue(LAYERS) * 2, 16); }
    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    { return box(0, 0, 0, 16, (state.getValue(LAYERS) - 1) * 2, 16); }
}
