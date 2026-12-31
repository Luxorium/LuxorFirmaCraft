/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.rotation.Node;
import net.dries007.tfc.fabric.rotation.RotationNetworkManager;
import net.dries007.tfc.fabric.rotation.SinkNode;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

final class PowerLoom extends BaseEntityBlock
{
    static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    static BlockEntityType<Data> type;
    static void register()
    {
        Block block=LFC.block("power_loom",PowerLoom::new);
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("power_loom"),FabricBlockEntityTypeBuilder.create(Data::new,block).build());
        ItemStorage.SIDED.registerForBlockEntity(LoomData::storage,type);
    }
    PowerLoom(Properties p) { super(p.strength(5f).noOcclusion().sound(BlockSoundSets.METAL)); registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context)
    { BlockState state=defaultBlockState().setValue(FACING,context.getHorizontalDirection()); return state.canSurvive(context.getLevel(),context.getClickedPos())?state:null; }
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos)
    { BlockPos below=pos.below(); BlockState support=level.getBlockState(below); return support.isFaceSturdy(level,below,Direction.UP) || support.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,LFC.id("solid_top_face"))); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction direction,BlockPos neighbor,BlockState next,RandomSource random)
    { return direction==Direction.DOWN && !state.canSurvive(level,pos)?Blocks.AIR.defaultBlockState():super.updateShape(state,level,ticks,pos,direction,neighbor,next,random); }
    @Override protected BlockState rotate(BlockState state,Rotation rotation) { return state.setValue(FACING,rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state,Mirror mirror) { return state.setValue(FACING,mirror.mirror(state.getValue(FACING))); }
    @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) { return net.minecraft.world.level.block.RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Data(pos,state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual)
    { return level.isClientSide()?null:createTickerHelper(actual,type,Data::tickPower); }
    @Override protected java.util.List<ItemStack> getDrops(BlockState state,LootParams.Builder loot)
    { return loot.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Data data && data.unresolved()?java.util.List.of():super.getDrops(state,loot); }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    { return level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Data data?data.use(server,player,hand):InteractionResult.SUCCESS; }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    { return level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof Data data?data.use(server,player,InteractionHand.MAIN_HAND):InteractionResult.SUCCESS; }

    static final class Data extends LoomData implements MechanicalPart
    {
        private final SinkNode node;
        private boolean registered;
        private float progressTicker;
        private float visualAngle, visualSpeed;
        private long visualTick;
        private boolean visualConnected;
        Data(BlockPos pos,BlockState state) { super(type,pos,state); node=new SinkNode(pos,state.getValue(FACING).getClockWise()) {}; }
        @Override protected boolean canPushManually() { return false; }
        @Override public Node mechanicalNode() { return node; }
        @Override public void mechanicalLoad()
        { if (!registered && level instanceof ServerLevel server) registered=RotationNetworkManager.get(server).add(node); }
        @Override public void mechanicalUnload()
        { if (registered && level instanceof ServerLevel server) RotationNetworkManager.get(server).remove(node); registered=false; }
        @Override public void setRemoved() { mechanicalUnload(); super.setRemoved(); }
        float visualAngle(float partial)
        {
            if (level==null || !visualConnected) return 0;
            float elapsed=Math.clamp(level.getGameTime()-visualTick+partial,0f,30f);
            return (float)Math.IEEEremainder(visualAngle+visualSpeed*elapsed,net.minecraft.util.Mth.TWO_PI);
        }
        static void tickPower(Level level,BlockPos pos,BlockState state,Data loom)
        {
            if (!(level instanceof ServerLevel server)) return;
            loom.mechanicalLoad();
            var rotation=loom.node.rotation();
            long now=server.getGameTime(); boolean connected=rotation!=null;
            if (connected!=loom.visualConnected || connected && now-loom.visualTick>=10)
            {
                loom.visualConnected=connected;
                loom.visualAngle=net.dries007.tfc.fabric.rotation.Rotation.angle(rotation,0);
                loom.visualSpeed=connected?rotation.direction().getAxisDirection().getStep()*rotation.speed():0;
                if (!Float.isFinite(loom.visualAngle)||!Float.isFinite(loom.visualSpeed)) { loom.visualAngle=0; loom.visualSpeed=0; }
                loom.visualTick=now; server.sendBlockUpdated(pos,state,state,Block.UPDATE_CLIENTS);
            }
            if (rotation!=null)
            {
                loom.progressTicker+=Math.abs(rotation.speed());
                if (loom.progressTicker>net.minecraft.util.Mth.TWO_PI/4f) { loom.progressTicker=0; loom.poweredPush(server); }
            }
            LoomData.tick(level,pos,state,loom);
        }
        @Override protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput out)
        { super.saveAdditional(out); out.putBoolean("loom_visual_connected",visualConnected); out.putFloat("loom_visual_angle",visualAngle); out.putFloat("loom_visual_speed",visualSpeed); out.putLong("loom_visual_tick",visualTick); }
        @Override protected void loadAdditional(net.minecraft.world.level.storage.ValueInput in)
        { super.loadAdditional(in); visualConnected=in.getBooleanOr("loom_visual_connected",false); visualAngle=in.getFloatOr("loom_visual_angle",0); visualSpeed=in.getFloatOr("loom_visual_speed",0); visualTick=in.getLongOr("loom_visual_tick",0); }
    }
}
