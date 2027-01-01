/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

abstract class MechanicalAxle extends BaseEntityBlock
{
    static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
    static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    final Mechanical.Kind kind;
    MechanicalAxle(Properties p, Mechanical.Kind kind)
    {
        super(p.mapColor(MapColor.WOOD).strength(2.5f).sound(BlockSoundSets.WOOD).pushReaction(PushReaction.POPPED));
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(AXIS, kind == Mechanical.Kind.ENCASED || kind == Mechanical.Kind.CLUTCH ? Direction.Axis.Y : Direction.Axis.X));
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(AXIS, context.getClickedFace().getAxis()); }
    @Override protected BlockState rotate(BlockState state, Rotation rotation)
    {
        Direction representative = Direction.fromAxisAndDirection(state.getValue(AXIS), Direction.AxisDirection.POSITIVE);
        return state.setValue(AXIS, rotation.rotate(representative).getAxis());
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Mechanical.Data(Mechanical.typeFor(kind), kind, pos, state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> actual)
    { return level.isClientSide() ? null : createTickerHelper(actual, Mechanical.typeFor(kind), Mechanical.Data::tick); }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    { if (level.getBlockEntity(pos) instanceof Mechanical.Data data && data.invalid()) level.destroyBlock(pos, true); }
    static final class Shaft extends MechanicalAxle implements WoodWater
    {
        Shaft(Properties p) { this(p, Mechanical.Kind.AXLE); }
        Shaft(Properties p, Mechanical.Kind kind) { super(p.noOcclusion(), kind); registerDefaultState(defaultBlockState().setValue(FLUID, Content.EMPTY)); }
        @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) { return net.minecraft.world.level.block.RenderShape.INVISIBLE; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(AXIS, FLUID); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return super.getStateForPlacement(c).setValue(FLUID, WoodWater.of(c.getLevel().getFluidState(c.getClickedPos()))); }
        @Override protected FluidState getFluidState(BlockState state) { return WoodWater.fluid(state); }
        @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess t, BlockPos p, Direction d, BlockPos n, BlockState next, RandomSource r)
        { FluidState fluid = WoodWater.fluid(s); if (!fluid.isEmpty()) t.scheduleTick(p, fluid.getType(), fluid.getType().getTickDelay(l)); return super.updateShape(s,l,t,p,d,n,next,r); }
        @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c)
        { return switch (s.getValue(AXIS)) { case X -> box(0,6,6,16,10,10); case Y -> box(6,0,6,10,16,10); case Z -> box(6,6,0,10,10,16); }; }
    }
    static final class Encased extends MechanicalAxle
    {
        Encased(Properties p) { super(p, Mechanical.Kind.ENCASED); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(AXIS); }
    }
    static final class Clutch extends MechanicalAxle
    {
        Clutch(Properties p) { super(p, Mechanical.Kind.CLUTCH); registerDefaultState(defaultBlockState().setValue(POWERED, false)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(AXIS, POWERED); }
        @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return super.getStateForPlacement(c).setValue(POWERED, c.getLevel().hasNeighborSignal(c.getClickedPos())); }
        @Override protected void neighborChanged(BlockState s, Level l, BlockPos p, Block block, Orientation orientation, boolean moved)
        {
            if (l.isClientSide()) return;
            boolean power = l.hasNeighborSignal(p);
            if (power != s.getValue(POWERED))
            {
                BlockState next = s.setValue(POWERED, power);
                l.setBlockAndUpdate(p, next);
                if (l.getBlockEntity(p) instanceof Mechanical.Data data) data.reconfigure(next);
            }
        }
        @Override protected boolean isSignalSource(BlockState state) { return true; }
    }
}
