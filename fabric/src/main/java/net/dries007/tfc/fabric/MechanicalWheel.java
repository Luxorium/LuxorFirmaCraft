/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class MechanicalWheel extends BaseEntityBlock
{
    static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    static final float MAX_SPEED = Mth.TWO_PI / 80f;
    MechanicalWheel(Properties p)
    {
        super(p.mapColor(MapColor.WOOD).strength(9f).noOcclusion().sound(BlockSoundSets.WOOD));
        registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.X));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(AXIS); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(AXIS, c.getHorizontalDirection().getAxis()); }
    @Override protected BlockState rotate(BlockState state, Rotation rotation)
    {
        Direction representative = Direction.fromAxisAndDirection(state.getValue(AXIS), Direction.AxisDirection.POSITIVE);
        return state.setValue(AXIS, rotation.rotate(representative).getAxis());
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return box(0,.125,0,16,15.875,16); }
    @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) { return net.minecraft.world.level.block.RenderShape.INVISIBLE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Mechanical.Data(Mechanical.typeFor(Mechanical.Kind.WHEEL), Mechanical.Kind.WHEEL, pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type)
    { return level.isClientSide() ? null : createTickerHelper(type, Mechanical.typeFor(Mechanical.Kind.WHEEL), Mechanical.Data::tick); }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    { if (level.getBlockEntity(pos) instanceof Mechanical.Data data && data.invalid()) level.destroyBlock(pos, true); }
    /** Upstream five-by-five flow and obstruction calculation; never loads a neighbor chunk. */
    static Float flow(ServerLevel level, BlockPos pos, Direction.Axis axis)
    {
        float contributing = 0, obstruction = 0;
        for (int h = -2; h <= 2; h++) for (int y = -2; y <= 2; y++)
        {
            if (h == 0 && y == 0) continue;
            BlockPos cursor = pos.offset(axis == Direction.Axis.X ? 0 : h, y, axis == Direction.Axis.Z ? 0 : h);
            if (!level.hasChunkAt(cursor)) return null;
            BlockState state = level.getBlockState(cursor);
            if (state.getBlock() == RiverWater.RIVER_BLOCK)
            {
                var vector = state.getValue(RiverWater.FLOW).getVector();
                float rate = (float) (axis == Direction.Axis.X ? -vector.z : vector.x);
                if (y < 0) contributing += rate; else obstruction += Math.abs(rate);
            }
            else if (state.is(Blocks.WATER)) obstruction += y < 0 ? .25f : 1f;
            else if (!state.isAir() && !state.getCollisionShape(level, cursor).isEmpty()) return null;
        }
        return contributing > 0 ? -Math.max(0, contributing - obstruction) : -Math.min(0, contributing + obstruction);
    }
}
