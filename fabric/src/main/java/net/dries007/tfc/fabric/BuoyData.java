/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class BuoyData extends BlockEntity
{
    int ropes; boolean hasTrap;
    private float windX,windZ,targetWindX,targetWindZ;
    private double phase,previousPhase; private boolean sampled;
    BuoyData(BlockPos pos,BlockState state) { super(Buoy.TYPE,pos,state); }
    static boolean canOccupy(Level level,BlockPos pos)
    { var state=level.getBlockState(pos);var fluid=state.getFluidState();return state.getBlock() instanceof LiquidBlock && fluid.isSource() && WoodWater.of(fluid)!=WoodWater.Content.EMPTY; }
    BlockPos trapPos() { return worldPosition.below(1+ropes); }
    boolean connected() { return hasTrap && level!=null && level.getBlockState(trapPos()).getBlock() instanceof LobsterTrap; }
    boolean disconnected() { return hasTrap && !connected(); }
    void attach(ItemStack stack,Player player)
    {
        if (!(level instanceof ServerLevel server) || hasTrap || !canOccupy(level,worldPosition.below())) return;
        var stored=stack.get(DataComponents.BLOCK_ENTITY_DATA);
        if (stored!=null && stored.type()!=LobsterTrap.TYPE) return;
        BlockPos pos=worldPosition.below();var fluid=WoodWater.of(level.getFluidState(pos));
        BlockState placed=LFC.block("lobster_trap").defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,player.getDirection().getOpposite()).setValue(WoodWater.FLUID,fluid);
        if (!server.setBlockAndUpdate(pos,placed)) return;
        if (!(server.getBlockEntity(pos) instanceof LobsterTrapData trap)) { server.setBlockAndUpdate(pos,placed.getFluidState().createLegacyBlock()); return; }
        if (stored!=null) stored.loadInto(trap,server.registryAccess());
        trap.applyComponentsFromItemStack(stack);trap.changed();stack.consume(1,player);
        hasTrap=true;ropes=0;changed();placeSound(server,pos);
    }
    static void placeSound(ServerLevel level,BlockPos pos)
    {
        var sounds=level.getBlockState(pos).getSounds(level);
        sounds.placeSound().ifPresent(sound->level.playSound(null,pos,sound.value(),SoundSource.BLOCKS,(sounds.volume()+1)/2,sounds.pitch()*.8f));
    }
    int sink(int maximum)
    {
        if (!(level instanceof ServerLevel server) || !connected() || maximum<=0) return 0;
        BlockPos from=trapPos(),cursor=from.below();int steps=0;
        while (steps<maximum && cursor.getY()>=server.getMinY() && canOccupy(server,cursor)) { cursor=cursor.below();steps++; }
        if (steps>0 && move(server,from,from.below(steps))) { ropes+=steps;lineEffects(server,SoundEvents.FISHING_BOBBER_SPLASH,from,from.below(steps));changed();return steps; }
        return 0;
    }
    void recall(Player player)
    {
        if (!(level instanceof ServerLevel server) || !connected() || ropes<=0) return;
        BlockPos from=trapPos(),cursor=from.above();int steps=0;
        while (steps<ropes && canOccupy(server,cursor)) { cursor=cursor.above();steps++; }
        if (steps>0 && move(server,from,from.above(steps))) { ropes-=steps;giveRopes(player,steps);lineEffects(server,SoundEvents.FISHING_BOBBER_RETRIEVE,from,from.above(steps));changed(); }
    }
    void release(Player player)
    {
        if (!(level instanceof ServerLevel server)) return;
        server.playSound(null,worldPosition,SoundEvents.LEAD_UNTIED,SoundSource.BLOCKS,1,1);giveRopes(player,ropes);ropes=0;hasTrap=false;changed();
    }
    private boolean move(ServerLevel server,BlockPos from,BlockPos to)
    {
        if (!(server.getBlockEntity(from) instanceof LobsterTrapData old) || !canOccupy(server,to)) return false;
        BlockState original=server.getBlockState(from),target=original.setValue(WoodWater.FLUID,WoodWater.of(server.getFluidState(to)));
        var out=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,server.registryAccess());old.saveCustomOnly(out);CompoundTag data=out.buildResult();
        if (!server.setBlockAndUpdate(to,target)) return false;
        if (!(server.getBlockEntity(to) instanceof LobsterTrapData next)) { server.setBlockAndUpdate(to,target.getFluidState().createLegacyBlock());return false; }
        next.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,server.registryAccess(),data)); next.setChanged();
        old.transferring=true;
        if (!server.setBlockAndUpdate(from,original.getFluidState().createLegacyBlock()))
        {
            old.transferring=false;next.transferring=true;server.setBlockAndUpdate(to,target.getFluidState().createLegacyBlock());return false;
        }
        return true;
    }
    private void lineEffects(ServerLevel server,SoundEvent sound,BlockPos from,BlockPos to)
    {
        server.playSound(null,worldPosition,sound,SoundSource.BLOCKS,1,1);
        double x=worldPosition.getX()+.5,z=worldPosition.getZ()+.5;
        server.sendParticles(ParticleTypes.SPLASH,x,worldPosition.getY(),z,8,.2,0,.2,.1);
        for(int y=Math.min(from.getY(),to.getY());y<=Math.max(from.getY(),to.getY());y++) server.sendParticles(Particles.BUBBLE,x,y+.5,z,2,.1,.3,.1,.05);
    }
    private static void giveRopes(Player player,int count)
    {
        if (player.isCreative()) return;
        while(count>0) { int n=Math.min(64,count);player.getInventory().placeItemBackInInventory(new ItemStack(LFC.item("rope"),n),Prediction.SERVER_ONLY);count-=n; }
    }
    static void tick(Level world,BlockPos pos,BlockState state,BuoyData data)
    {
        if (world instanceof ServerLevel server)
        {
            if (world.getGameTime()%40!=0 && data.sampled) return;
            var date=CalendarSystem.now(server);var wind=SurvivalWeather.wind(server,pos,date.ticks(),date.daysInMonth());
            data.targetWindX=wind.x;data.targetWindZ=wind.y;data.sampled=true;data.setChanged();world.sendBlockUpdated(pos,state,state,Block.UPDATE_CLIENTS);
        }
        else
        {
            if (!data.sampled) { data.windX=data.targetWindX;data.windZ=data.targetWindZ;data.sampled=true; }
            data.windX=Mth.lerp(.02f,data.windX,data.targetWindX);data.windZ=Mth.lerp(.02f,data.windZ,data.targetWindZ);
            data.previousPhase=data.phase;data.phase+=1+data.windStrength()*1.5;
        }
    }
    float windStrength() { return Math.clamp(Mth.sqrt(windX*windX+windZ*windZ)/.5f,0,1); }
    float windX() { return windX; } float windZ() { return windZ; }
    double phase(float partial) { return Mth.lerp(partial,previousPhase,phase); }
    void changed() { setChanged();if(level!=null)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_ALL); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider lookup) { return saveCustomOnly(lookup); }
    @Override protected void loadAdditional(ValueInput in)
    { super.loadAdditional(in);ropes=Math.max(0,in.getIntOr("ropes",0));hasTrap=in.getBooleanOr("hasTrap",false);targetWindX=in.getFloatOr("windX",0);targetWindZ=in.getFloatOr("windZ",0); }
    @Override protected void saveAdditional(ValueOutput out)
    { super.saveAdditional(out);out.putInt("ropes",ropes);out.putBoolean("hasTrap",hasTrap);out.putFloat("windX",targetWindX);out.putFloat("windZ",targetWindZ); }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
    {
        super.preRemoveSideEffects(pos,state);if (!(level instanceof ServerLevel))return;
        int remaining=ropes;while(remaining>0) { int count=Math.min(64,remaining);Block.popResource(level,pos,new ItemStack(LFC.item("rope"),count));remaining-=count; }
        ropes=0;
    }
}
