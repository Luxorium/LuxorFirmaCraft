/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class SteelPump extends BaseEntityBlock
{
    static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    private static BlockEntityType<Data> type;
    static void register()
    {
        Block block=LFC.block("steel_pump",SteelPump::new);
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("pump"),FabricBlockEntityTypeBuilder.create(Data::new,block).build());
    }
    SteelPump(Properties p) { super(p.strength(5f).sound(BlockSoundSets.METAL).forceSolidOn()); registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING,c.getHorizontalDirection()); }
    @Override protected BlockState rotate(BlockState state,net.minecraft.world.level.block.Rotation rotation) { return state.setValue(FACING,rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state,net.minecraft.world.level.block.Mirror mirror) { return state.setValue(FACING,mirror.mirror(state.getValue(FACING))); }
    @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) { return net.minecraft.world.level.block.RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context)
    {
        Direction d=state.getValue(FACING).getOpposite();
        VoxelShape body=switch(d) { case NORTH->box(4,5,0,10,11,16); case EAST->box(0,5,4,16,11,10); case SOUTH->box(6,5,0,12,11,16); default->box(0,5,6,16,11,12); };
        return Shapes.or(box(5,0,5,11,5,11),body);
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Data(pos,state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual)
    { return level.isClientSide()?null:createTickerHelper(actual,type,Data::tick); }
    static final class Data extends BlockEntity
    {
        private static final int MAX_COST=16, MAX_FILL=32;
        private record Path(BlockPos pos,int cost) {}
        Data(BlockPos pos,BlockState state) { super(type,pos,state); }
        static void tick(Level world,BlockPos pos,BlockState state,Data data)
        {
            if (!(world instanceof ServerLevel level) || level.getGameTime()%40!=0) return;
            operate(level,pos,state);
        }
        static void operate(ServerLevel level,BlockPos pos,BlockState state)
        {
            Direction facing=state.getValue(FACING); BlockPos output=pos.relative(facing);
            if (!level.hasChunkAt(output)) return;
            Fluid fluid=rotating(level,pos,facing)?findFluid(level,pos):null;
            BlockState existing=level.getBlockState(output);
            if (fluid==null) { clear(level,output,existing); return; }
            if (existing.getBlock() instanceof StoneAqueduct) return;
            int filled=fill(level,output,existing,fluid);
            if (filled==2) flood(level,pos,output,fluid);
        }
        private static boolean rotating(ServerLevel level,BlockPos pos,Direction facing)
        {
            BlockPos shaft=pos.relative(facing.getOpposite()), base=shaft.relative(facing.getOpposite());
            if (!level.hasChunkAt(shaft)||!level.hasChunkAt(base)) return false;
            BlockState a=level.getBlockState(shaft), b=level.getBlockState(base);
            if (!(a.getBlock() instanceof HeatingCrankshaft) || !(b.getBlock() instanceof HeatingCrankshaft)
                || a.getValue(HeatingCrankshaft.PART)!=HeatingCrankshaft.Part.SHAFT || b.getValue(HeatingCrankshaft.PART)!=HeatingCrankshaft.Part.BASE
                || a.getValue(HeatingCrankshaft.FACING)!=facing || b.getValue(HeatingCrankshaft.FACING)!=facing
                || !(level.getBlockEntity(base) instanceof HeatingCrankshaft.Data crank)) return false;
            var rotation=crank.mechanicalNode().rotation(); return rotation!=null && rotation.speed()!=0;
        }
        private static Fluid findFluid(ServerLevel level,BlockPos start)
        {
            BlockPos below=start.below(); if (!level.hasChunkAt(below) || !(level.getBlockState(below).getBlock() instanceof HeatingPipe)) return null;
            var queue=new ArrayDeque<Path>(); Set<BlockPos> seen=new HashSet<>(); queue.add(new Path(below,1)); seen.add(below);
            while(!queue.isEmpty())
            {
                Path path=queue.remove(); BlockState pipe=level.getBlockState(path.pos());
                for(Direction d:Direction.values())
                {
                    BlockPos next=path.pos().relative(d); if (seen.contains(next)||!level.hasChunkAt(next)) continue;
                    BlockState adjacent=level.getBlockState(next);
                    if (adjacent.getBlock() instanceof HeatingPipe)
                    { if (path.cost()<MAX_COST) { seen.add(next); queue.add(new Path(next,path.cost()+1)); } }
                    else if (pipe.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d)) && !pipe.getFluidState().isEmpty()
                        && pipe.getFluidState().getType()==adjacent.getFluidState().getType() && isFluidBlock(adjacent)) return adjacent.getFluidState().getType();
                }
            }
            return null;
        }
        private static boolean isFluidBlock(BlockState state)
        { return !state.getFluidState().isEmpty() && state.getBlock()==state.getFluidState().getType().defaultFluidState().createLegacyBlock().getBlock(); }
        private static boolean sameFluid(Fluid expected,Fluid actual)
        { return expected==actual || expected instanceof FlowingFluid flow && (flow.getSource().getType()==actual || flow.getFlowing(1).getType()==actual); }
        // Returns 2 for already filled, 1 for filled now and 0 for an incompatible destination.
        private static int fill(ServerLevel level,BlockPos pos,BlockState state,Fluid fluid)
        {
            if (state.getFluidState().getType()==fluid) return 2;
            if (state.isAir() || sameFluid(fluid,state.getFluidState().getType()) && isFluidBlock(state))
            {
                BlockState source=fluid.defaultFluidState().createLegacyBlock();
                if (source.isAir() || !level.setBlockAndUpdate(pos,source)) return 0;
                level.scheduleTick(pos,fluid,fluid.getTickDelay(level)); return 1;
            }
            if (state.getBlock() instanceof LiquidBlockContainer container && container.canPlaceLiquid(null,level,pos,state,fluid.defaultFluidState()))
                return container.placeLiquid(level,pos,state,fluid.defaultFluidState())?1:0;
            return 0;
        }
        private static void flood(ServerLevel level,BlockPos pump,BlockPos output,Fluid fluid)
        {
            var queue=new ArrayDeque<BlockPos>(); Set<BlockPos> seen=new HashSet<>(); queue.add(output); seen.add(output); seen.add(pump);
            BlockPos next=null; int total=0;
            while(!queue.isEmpty())
            {
                BlockPos previous=queue.remove();
                for(Direction d:Direction.Plane.HORIZONTAL)
                {
                BlockPos current=previous.relative(d); if (!seen.add(current)) continue;
                if (!level.hasChunkAt(current)||!level.hasChunkAt(current.below())) return;
                BlockState state=level.getBlockState(current); var contents=state.getFluidState();
                boolean same=sameFluid(fluid,contents.getType());
                if (state.isAir() || same)
                {
                    BlockPos below=current.below(); BlockState support=level.getBlockState(below);
                    if (!(support.getFluidState().isSourceOfType(fluid)||support.isFaceSturdy(level,below,Direction.UP))) return;
                    if (next==null && (state.isAir()||!contents.isSource())) next=current;
                    if (++total>=MAX_FILL) return;
                    queue.add(current);
                }
                else if (!state.isFaceSturdy(level,current,d.getOpposite())) return;
                }
            }
            if (next!=null) { level.setBlockAndUpdate(next,fluid.defaultFluidState().createLegacyBlock()); level.scheduleTick(next,fluid,fluid.getTickDelay(level)); }
        }
        private static void clear(ServerLevel level,BlockPos pos,BlockState state)
        {
            Fluid fluid=state.getFluidState().getType(); if (fluid==Fluids.EMPTY) return;
            for(Direction d:Direction.Plane.HORIZONTAL) { BlockPos n=pos.relative(d); if (!level.hasChunkAt(n) || level.getFluidState(n).isSourceOfType(fluid)) return; }
            if (isFluidBlock(state)) level.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            else if (state.getBlock() instanceof BucketPickup pickup) pickup.pickupBlock(null,level,pos,state);
        }
        @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
        { super.preRemoveSideEffects(pos,state); if (level instanceof ServerLevel server) { BlockPos out=pos.relative(state.getValue(FACING)); if (server.hasChunkAt(out)) clear(server,out,server.getBlockState(out)); } }
    }
}
