/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.rotation.Rotation;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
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
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class TripHammer extends BaseEntityBlock
{
    static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    static final TagKey<Item> HAMMERS=TagKey.create(Registries.ITEM,LFC.id("trip_hammers"));
    private static BlockEntityType<Data> type;
    static void register()
    {
        Block block=LFC.block("trip_hammer",TripHammer::new);
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("trip_hammer"),FabricBlockEntityTypeBuilder.create(Data::new,block).build());
    }
    TripHammer(Properties p) { super(p.strength(3f).noOcclusion().sound(BlockSoundSets.METAL).pushReaction(net.minecraft.world.level.material.PushReaction.POPPED)); registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite()); }
    @Override protected BlockState rotate(BlockState state,net.minecraft.world.level.block.Rotation rotation) { return state.setValue(FACING,rotation.rotate(state.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState state,Mirror mirror) { return state.setValue(FACING,mirror.mirror(state.getValue(FACING))); }
    @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) { return net.minecraft.world.level.block.RenderShape.MODEL; }
    private static VoxelShape part(Direction d,double x,double y,double z,double X,double Y,double Z)
    { return switch(d) {case NORTH->box(x,y,z,X,Y,Z); case EAST->box(16-Z,y,x,16-z,Y,X); case SOUTH->box(16-X,y,16-Z,16-x,Y,16-z); default->box(z,y,16-X,Z,Y,16-x);}; }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context)
    { Direction d=state.getValue(FACING); return Shapes.or(part(d,11,0,0,13,16,10),part(d,3,0,0,5,16,10),part(d,5,0,0,11,2,10)); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Data(pos,state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual)
    { return level.isClientSide()?null:createTickerHelper(actual,type,Data::tick); }
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    {
        if (!(level.getBlockEntity(pos) instanceof Data data) || data.unresolved!=null || !data.hammer().isEmpty() || !held.is(HAMMERS)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) { data.slots.set(0,held.copyWithCount(1)); if (!player.isCreative()) held.shrink(1); data.sync(server); }
        return InteractionResult.SUCCESS;
    }
    @Override protected java.util.List<ItemStack> getDrops(BlockState state,LootParams.Builder loot)
    { return loot.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Data data && data.unresolved!=null?java.util.List.of():super.getDrops(state,loot); }
    static final class Data extends BlockEntity
    {
        private final NonNullList<ItemStack> slots=NonNullList.withSize(1,ItemStack.EMPTY);
        private CompoundTag unresolved;
        private int cooldown=10;
        private float lastAngle=Float.NEGATIVE_INFINITY, visualAngle, visualSpeed;
        private long visualTick;
        private boolean visualConnected;
        private Direction visualDirection=Direction.UP;
        Data(BlockPos pos,BlockState state) { super(type,pos,state); }
        ItemStack hammer() { return slots.get(0); }
        float visualAngle(float partial)
        {
            if (level==null || !visualConnected) return 0;
            float elapsed=Math.clamp(level.getGameTime()-visualTick+partial,0f,30f);
            float angle=(float)Math.IEEEremainder(visualAngle+visualSpeed*elapsed,Mth.TWO_PI);
            return angle<0?angle+Mth.TWO_PI:angle;
        }
        float visualSpeed() { return visualSpeed; }
        Direction visualDirection() { return visualDirection; }
        boolean visualConnected() { return visualConnected; }
        private void sync(ServerLevel server) { setChanged(); server.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS); }
        static void tick(Level world,BlockPos pos,BlockState state,Data data)
        {
            if (!(world instanceof ServerLevel level) || data.unresolved!=null) return;
            BlockPos above=pos.above(); Rotation rotation=null;
            if (level.hasChunkAt(above) && level.getBlockState(above).getBlock() instanceof MechanicalAxle.Shaft axle
                && axle.kind==Mechanical.Kind.BLADED && level.getBlockEntity(above) instanceof Mechanical.Data shaft) rotation=shaft.mechanicalNode().rotation();
            long now=level.getGameTime(); boolean connected=rotation!=null;
            if (connected!=data.visualConnected || connected && now-data.visualTick>=10)
            {
                data.visualConnected=connected; data.visualAngle=connected?rotation.angle(0):0; data.visualSpeed=connected?rotation.speed():0;
                data.visualDirection=connected?rotation.positiveDirection():Direction.UP; data.visualTick=now;
                level.sendBlockUpdated(pos,state,state,Block.UPDATE_CLIENTS);
            }
            int cooldown=data.cooldown--;
            if (rotation==null) { data.lastAngle=Float.NEGATIVE_INFINITY; return; }
            float angle=rotation.angle(1)*Mth.RAD_TO_DEG;
            if (cooldown>0 || data.hammer().isEmpty()) { data.lastAngle=angle; return; }
            float min=Math.min(angle,data.lastAngle), max=Math.max(angle,data.lastAngle);
            if (angle>90 && angle<270 && min>0 && min<180 && max>180)
            {
                if (rotation.positiveDirection()!=state.getValue(FACING).getClockWise()) { level.destroyBlock(pos,true); return; }
                BlockPos anvilPos=pos.relative(state.getValue(FACING));
                if (level.hasChunkAt(anvilPos) && level.getBlockState(anvilPos).getBlock() instanceof AnvilBlock block && !block.rock
                    && level.getBlockEntity(anvilPos) instanceof AnvilData anvil && rotation.positiveSpeed()>0)
                {
                    level.playSound(null,pos,AnvilBlock.HIT,SoundSource.BLOCKS,.4f,.2f);
                    if (anvil.workRemotely(AnvilStep.HIT_LIGHT,12,true))
                    {
                        data.hammer().hurtAndBreak(1,level,null,broken->level.playSound(null,pos,SoundEvents.ITEM_BREAK,SoundSource.BLOCKS,1,1));
                        data.sync(level);
                    }
                    data.cooldown=Mth.ceil(.8f*Mth.TWO_PI/rotation.positiveSpeed());
                }
            }
            data.lastAngle=angle;
        }
        @Override protected void saveAdditional(ValueOutput out)
        {
            super.saveAdditional(out); if (unresolved!=null) out.store("inventory",CompoundTag.CODEC,unresolved); else ContainerHelper.saveAllItems(out,slots);
            out.putBoolean("visualConnected",visualConnected); out.putFloat("visualAngle",visualAngle); out.putFloat("visualSpeed",visualSpeed); out.putLong("visualTick",visualTick); out.putInt("visualDirection",visualDirection.get3DDataValue());
        }
        @Override protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in); unresolved=PotterySavedInventory.load(in,"inventory",slots);
            visualConnected=in.getBooleanOr("visualConnected",false); visualAngle=in.getFloatOr("visualAngle",0); visualSpeed=in.getFloatOr("visualSpeed",0); visualTick=in.getLongOr("visualTick",0); visualDirection=Direction.from3DDataValue(in.getIntOr("visualDirection",1));
        }
        @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
        @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) { return saveCustomOnly(registries); }
        @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
        {
            super.preRemoveSideEffects(pos,state);
            if (!(level instanceof ServerLevel server)) return;
            if (unresolved!=null) { ItemStack recovery=new ItemStack(state.getBlock().asItem()); CompoundTag tag=new CompoundTag(); tag.put("inventory",unresolved.copy()); recovery.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(type,tag)); Block.popResource(server,pos,recovery); }
            else Block.popResource(server,pos,slots.get(0).copyAndClear());
        }
    }
}
