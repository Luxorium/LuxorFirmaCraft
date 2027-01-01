/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.rotation.Node;
import net.dries007.tfc.fabric.rotation.RotationNetworkManager;
import net.dries007.tfc.fabric.rotation.SourceNode;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;

final class MechanicalMotor extends BaseEntityBlock
{
    static final EnumProperty<Direction.Axis> AXIS=BlockStateProperties.AXIS;
    private static BlockEntityType<Data> type;
    static void register()
    {
        Block block=LFC.block("creative_motor", MechanicalMotor::new);
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("creative_motor"),FabricBlockEntityTypeBuilder.create(Data::new,block).build());
    }
    MechanicalMotor(Properties properties) { super(properties.strength(5f,6f).requiresCorrectToolForDrops().sound(BlockSoundSets.METAL).noLootTable()); registerDefaultState(defaultBlockState().setValue(AXIS,Direction.Axis.Y)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(AXIS); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(AXIS,context.getClickedFace().getAxis()); }
    @Override protected BlockState rotate(BlockState state,Rotation rotation)
    { return state.setValue(AXIS,rotation.rotate(Direction.fromAxisAndDirection(state.getValue(AXIS),Direction.AxisDirection.POSITIVE)).getAxis()); }
    @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) { return net.minecraft.world.level.block.RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Data(pos,state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual)
    { return level.isClientSide()?null:createTickerHelper(actual,type,Data::tick); }
    @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
    { if (level.getBlockEntity(pos) instanceof Data data && data.invalid) level.destroyBlock(pos,true); }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    {
        Direction.Axis axis=state.getValue(AXIS), interactable=axis==Direction.Axis.X?Direction.Axis.Z:Direction.Axis.X;
        if (hit.getDirection().getAxis()!=interactable) return InteractionResult.PASS;
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof Data data)
        { data.step=Math.clamp(data.step+(hit.getDirection().getAxisDirection()==Direction.AxisDirection.POSITIVE?1:-1),-8,8); data.setChanged(); }
        return InteractionResult.SUCCESS;
    }
    static final class Data extends BlockEntity implements MechanicalPart
    {
        private final SourceNode node;
        private boolean registered,invalid;
        private int step;
        Data(BlockPos pos,BlockState state)
        {
            super(type,pos,state);
            Direction.Axis axis=state.getValue(AXIS);
            node=new SourceNode(pos,Node.ofAxis(axis),Direction.fromAxisAndDirection(axis,Direction.AxisDirection.POSITIVE),0) {};
        }
        @Override public Node mechanicalNode() { return node; }
        @Override public void mechanicalLoad()
        {
            if (registered||invalid||!(level instanceof ServerLevel server)) return;
            if (RotationNetworkManager.get(server).addSource(node)) registered=true;
            else { invalid=true; setChanged(); server.scheduleTick(worldPosition,getBlockState().getBlock(),4); }
        }
        @Override public void mechanicalUnload() { if (registered && level instanceof ServerLevel server) RotationNetworkManager.get(server).remove(node); registered=false; }
        @Override public void setRemoved() { mechanicalUnload(); super.setRemoved(); }
        static void tick(Level level,BlockPos pos,BlockState state,Data data)
        {
            if (!(level instanceof ServerLevel server)) return;
            if (data.invalid) { server.scheduleTick(pos,state.getBlock(),1); return; }
            data.mechanicalLoad();
            var rotation=data.node.rotation(); rotation.tick(); rotation.setSpeed(data.step*Mth.TWO_PI/(40f*8f));
            if (server.getGameTime()%40==0) data.setChanged();
        }
        @Override protected void saveAdditional(ValueOutput out) { super.saveAdditional(out); out.putFloat("rtAngle",node.rotation().angle()); out.putFloat("rtSpeed",node.rotation().speed()); out.putInt("step",step); out.putBoolean("invalid",invalid); }
        @Override protected void loadAdditional(ValueInput in) { super.loadAdditional(in); node.rotation().set(in.getFloatOr("rtAngle",0),in.getFloatOr("rtSpeed",0)); step=Math.clamp(in.getIntOr("step",0),-8,8); invalid=in.getBooleanOr("invalid",false); }
    }
}
