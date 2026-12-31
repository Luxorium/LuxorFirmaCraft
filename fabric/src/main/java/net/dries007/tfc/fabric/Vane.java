/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class Vane extends BaseEntityBlock
{
    static final BooleanProperty ATTACHED=BooleanProperty.create("attached_wind_devices");
    private static BlockEntityType<Data> type;
    static void register()
    {
        Block block=LFC.block("vane",Vane::new);
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("vane"),FabricBlockEntityTypeBuilder.create(Data::new,block).build());
    }
    Vane(Properties p) { super(p.strength(3).sound(BlockSoundSets.METAL).requiresCorrectToolForDrops().noOcclusion()); registerDefaultState(defaultBlockState().setValue(ATTACHED,false)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(ATTACHED); }
    private static boolean anemometer(BlockState state) { return LFC.id("anemometer").equals(BuiltInRegistries.BLOCK.getKey(state.getBlock())); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return defaultBlockState().setValue(ATTACHED,anemometer(c.getLevel().getBlockState(c.getClickedPos().below()))); }
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos)
    { return anemometer(level.getBlockState(pos.below())) || Block.canSupportCenter(level,pos.below(),Direction.UP); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction direction,BlockPos neighbor,BlockState next,RandomSource random)
    { return direction==Direction.DOWN ? (!state.canSurvive(level,pos)?Blocks.AIR.defaultBlockState():state.setValue(ATTACHED,anemometer(next))) : state; }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) { return box(6,0,6,10,state.getValue(ATTACHED)?6:12,10); }
    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected int getSignal(BlockState state,BlockGetter level,BlockPos pos,Direction side) { return level.getBlockEntity(pos) instanceof Data data ? data.signal() : 0; }
    @Override protected int getDirectSignal(BlockState state,BlockGetter level,BlockPos pos,Direction side) { return side==Direction.UP?getSignal(state,level,pos,side):0; }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Data(pos,state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual) { return createTickerHelper(actual,type,Data::tick); }
    static final class Data extends BlockEntity
    {
        private float targetAngle,angle,speed,referenceAngle;
        private boolean rotating,initialized;
        Data(BlockPos pos,BlockState state) { super(type,pos,state); }
        static void tick(Level world,BlockPos pos,BlockState state,Data data)
        {
            if (world instanceof ServerLevel level)
            {
                if (level.getGameTime()%40!=0) return;
                CalendarDate date=CalendarSystem.now(level);
                var wind=SurvivalWeather.wind(level,pos,date.ticks(),date.daysInMonth());
                float target=(float)Mth.atan2(wind.y,wind.x), nextSpeed=Mth.clampedMap(wind.length(),0,.5f,0,.025f);
                int old=data.signal(); boolean changed=data.targetAngle!=target || data.speed!=nextSpeed;
                data.angle=target; data.targetAngle=target; data.speed=nextSpeed;
                if (changed) { data.setChanged(); level.sendBlockUpdated(pos,state,state,Block.UPDATE_CLIENTS); }
                if (old!=data.signal()) { level.updateNeighborsAt(pos,state.getBlock()); level.updateNeighborsAt(pos.below(),state.getBlock()); }
            }
            else
            {
                if (world.getGameTime()%40==0) data.targetAngle=data.referenceAngle;
                data.rotating=Math.abs(data.angle-data.targetAngle)>data.speed;
                if (data.rotating) data.angle=data.targetAngle>data.angle?Math.min(data.targetAngle,data.angle+data.speed):Math.max(data.targetAngle,data.angle-data.speed);
                else if (data.speed>0) { float rand=world.getRandom().nextFloat()-.5f; if (Math.abs(rand)<.3f) rand=rand<0?-.3f:.3f; data.targetAngle+=rand*Mth.TWO_PI/72f; data.rotating=true; }
            }
        }
        int signal()
        {
            float angle=targetAngle<0?targetAngle+Mth.TWO_PI:targetAngle; angle+=Mth.HALF_PI; if (angle>Mth.TWO_PI) angle-=Mth.TWO_PI;
            float degrees=angle*Mth.RAD_TO_DEG;
            for(int i=1;i<=15;i++) if (degrees<=i*22.5f+11.25f && degrees>=i*22.5f-11.25f) return i;
            return 0;
        }
        float angle(float partial) { if (!rotating) return angle; return targetAngle>angle?Math.min(targetAngle,angle+speed*partial):Math.max(targetAngle,angle-speed*partial); }
        @Override protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput out)
        { super.saveAdditional(out); out.putFloat("targetAngle",targetAngle); out.putFloat("angle",angle); out.putFloat("windSpeed",speed); }
        @Override protected void loadAdditional(net.minecraft.world.level.storage.ValueInput in)
        {
            super.loadAdditional(in); targetAngle=in.getFloatOr("targetAngle",0); referenceAngle=targetAngle; float incoming=in.getFloatOr("angle",0); speed=in.getFloatOr("windSpeed",0);
            if (!(level!=null && level.isClientSide() && initialized)) angle=incoming;
            initialized=true;
        }
        @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
        @Override public net.minecraft.nbt.CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) { return saveCustomOnly(registries); }
        @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
        { super.preRemoveSideEffects(pos,state); if (level instanceof ServerLevel server) server.updateNeighborsAt(pos.below(),state.getBlock()); }
    }
}
