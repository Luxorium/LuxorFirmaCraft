/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.dries007.tfc.fabric.util.data.Fuel;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

final class FireboxData extends BlockEntity implements BellowsConsumer
{
    private static final TagKey<Block> INSULATION=TagKey.create(Registries.BLOCK,LFC.id("heat_insulation"));
    private static final TagKey<Block> PASSABLE=TagKey.create(Registries.BLOCK,LFC.id("heat_passable"));
    final SimpleContainerData meters=new SimpleContainerData(3);
    final SimpleContainer inventory=new SimpleContainer(16) { @Override public void setChanged() { super.setChanged(); FireboxData.this.setChanged(); } };
    List<CompoundTag> unresolved=List.of(); private List<BlockPos> operable=List.of();
    int burnTicks,airTicks,heatingCount; float temperature,burnTemperature;
    long lastPlayerTick=-1,heatingTimestamp; private boolean needsScan=true;
    FireboxData(BlockPos pos,BlockState state) { super(Firebox.type,pos,state); }
    boolean reserved(int slot) { return FirepitInventory.reserved(unresolved,slot); }
    @Override public void intakeAir(int amount) { airTicks=Math.clamp(airTicks+amount,0,600); setChanged(); }
    boolean light(ServerLevel level)
    {
        if(burnTicks>0) return true;
        cascade(); if(!consumeFuel()) return false;
        lastPlayerTick=CalendarSystem.playerTicks(level); level.setBlockAndUpdate(worldPosition,getBlockState().setValue(LIT,true)); setChanged(); return true;
    }
    boolean extinguish(ServerLevel level)
    {
        level.setBlockAndUpdate(worldPosition,getBlockState().setValue(LIT,false)); burnTicks=0; burnTemperature=0; temperature=0; setChanged(); return true;
    }
    private boolean consumeFuel()
    {
        if(reserved(0)) return false;
        ItemStack stack=inventory.getItem(0); Fuel fuel=Fuel.get(stack);
        if(stack.isEmpty() || fuel==null || fuel.duration()<=0) return false;
        inventory.removeItem(0,1); burnTicks+=fuel.duration(); burnTemperature=fuel.temperature(); cascade(); return true;
    }
    private void cascade()
    {
        if(!unresolved.isEmpty()) return;
        int open=0;
        for(int i=0;i<16;i++) if(!inventory.getItem(i).isEmpty())
        { if(i>open) { inventory.setItem(open,inventory.getItem(i)); inventory.setItem(i,ItemStack.EMPTY); } open++; }
    }
    static void tick(Level world,BlockPos pos,BlockState state,FireboxData box)
    {
        if(!(world instanceof ServerLevel level)) return;
        long now=CalendarSystem.playerTicks(level), elapsed=box.lastPlayerTick<0?1:Math.max(0,now-box.lastPlayerTick);
        box.cascade();
        boolean lit=state.getValue(LIT), wasLit=lit, wasHeating=box.running(), exhausted=false; long missed=Math.max(0,elapsed-1), remaining=missed;
        while(lit && remaining>0)
        {
            int spent=(int)Math.min(remaining,Math.max(0,box.burnTicks)); box.burnTicks-=spent; remaining-=spent;
            if(box.burnTicks<=0 && !box.consumeFuel() && remaining>0) { lit=false; exhausted=true; }
        }
        // Completed chamber heating is replayed even if fuel is still burning.
        if(wasLit && missed>0 && wasHeating && box.heatingTimestamp+box.duration()<=now-remaining)
        { box.scan(level,now); box.heatPlaced(level,true,remaining); }
        if(exhausted) { box.burnTicks=0; box.burnTemperature=0; box.temperature=0; }
        if(lit && elapsed>0)
        {
            if(box.burnTicks>0) box.burnTicks-=box.airTicks>0?2:1;
            if(box.burnTicks<=0 && !box.consumeFuel()) { lit=false; box.burnTicks=0; box.burnTemperature=0; box.temperature=0; }
        }
        else if(!lit && box.burnTemperature>0)
        { box.burnTicks=0; box.burnTemperature=0; box.temperature=0; }
        if(box.airTicks>0) box.airTicks--;
        if(box.temperature>0 || box.burnTemperature>0)
        {
            box.temperature=HeatCapability.adjustDeviceTemp(box.temperature,box.burnTemperature,box.airTicks,false);
            DeviceHeat.provide(level,pos.above(),box.temperature);
        }
        if(box.needsScan || level.getGameTime()%200==0) box.scan(level,now);
        if(!box.running()) box.heatingTimestamp=now;
        if(box.heatingTimestamp!=0 && box.running() && now-box.heatingTimestamp>=box.duration()) box.heatPlaced(level,false,0);
        box.lastPlayerTick=now; box.meters.set(0,(int)box.temperature); box.meters.set(1,box.heatingCount);
        box.meters.set(2,box.heatingTimestamp==0 ? -1 : (int)Math.clamp((box.duration()-(now-box.heatingTimestamp)+19)/20,0,Short.MAX_VALUE));
        if(lit!=state.getValue(LIT)) level.setBlockAndUpdate(pos,state.setValue(LIT,lit));
        box.setChanged();
    }
    private int capacity() { return temperature>=730?128:64; }
    int duration()
    {
        int hour=1200,max=capacity();
        float blocks=Math.clamp(heatingCount/(float)max,0,1)*hour*24;
        float heat=Math.clamp((temperature-700)/(1600f-700),0,1)*hour*6;
        return (int)Math.max(3*hour,3*hour+blocks-heat);
    }
    private boolean running() { return temperature>0 && heatingCount>=4 && Math.abs(temperature-burnTemperature)<=601; }
    private void scan(ServerLevel level,long now)
    {
        needsScan=false; List<BlockPos> positions=floodfill(level); if(heatingCount!=positions.size()) heatingTimestamp=now;
        operable=positions; heatingCount=positions.size();
    }
    private List<BlockPos> floodfill(ServerLevel level)
    {
        if(temperature<=0) return List.of();
        List<BlockPos> positions=new ArrayList<>(); Set<BlockPos> seen=new HashSet<>(); ArrayDeque<BlockPos> queue=new ArrayDeque<>();
        BlockPos above=worldPosition.above(); positions.add(above); seen.add(above); queue.add(above);
        while(!queue.isEmpty())
        {
            BlockPos current=queue.removeFirst(); if(positions.size()>=capacity()) return List.of();
            for(Direction side:Direction.values())
            {
                BlockPos next=current.relative(side); if(next.equals(worldPosition) || seen.contains(next)) continue;
                if(!level.hasChunkAt(next)) return List.of(); BlockState state=level.getBlockState(next);
                boolean exterior=state.is(INSULATION) && (state.isFaceSturdy(level,next,side.getOpposite()) || state.getBlock() instanceof DoorBlock);
                if(exterior) continue;
                if(state.canOcclude() && !state.is(PASSABLE)) return List.of();
                for(Direction invalid:Direction.values()) if(invalid!=Direction.UP && next.equals(worldPosition.relative(invalid))) return List.of();
                seen.add(next); positions.add(next); queue.addLast(next);
            }
        }
        return positions;
    }
    private void heatPlaced(ServerLevel level,boolean skipped,long coolTicks)
    {
        long now=CalendarSystem.playerTicks(level);
        for(BlockPos pos:operable) if(level.getBlockEntity(pos) instanceof PotteryPlacedItem.Data placed && placed.unresolved==null)
        {
            if(!skipped && level.getRandom().nextFloat()<.01f) level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,1,0,0,0,.01);
            boolean changed=false;
            for(int i=0;i<placed.items.size();i++)
            {
                ItemStack item=placed.items.get(i); if(item.isEmpty()) continue;
                HeatComponent heat=item.get(HeatComponent.TYPE); Metals.Heat definition=Metals.heat(item);
                if(heat==null && definition==null) continue;
                float cap=heat!=null?heat.capacity(item):definition.capacity(); if(cap<=0 || Float.isNaN(cap)) continue;
                float previous=heat==null?0:heat.temperature(item,now);
                float current=skipped?Math.max(previous,temperature):HeatCapability.addTemp(previous,cap,temperature,3);
                item.set(HeatComponent.TYPE,new HeatComponent(heat==null?0:heat.heatCapacity(),current,now)); changed=true;
                if(skipped || level.getGameTime()%20==0)
                {
                    var input=new FirepitHeatingRecipe.Input(item);
                    var recipe=level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE,input,level).map(h->h.value()).orElse(null);
                    if(recipe!=null && current>=recipe.temperature())
                    {
                        ItemStack output=recipe.assemble(input);
                        if(!recipe.output().item().isEmpty() && output.isEmpty()) continue;
                        if(!output.isEmpty() && recipe.output().chance()<1 && level.getRandom().nextFloat()>=recipe.output().chance()) output=ItemStack.EMPTY;
                        if(!output.isEmpty())
                        {
                            if(recipe.output().copyFood()) output=Survival.copyAge(level,item,output);
                            HeatComponent.setTemperature(output,level,current);
                        }
                        placed.items.set(i,output);
                        item=output;
                    }
                }
                // The output may be the unchanged input and may have a
                // different heat capacity from the original input.
                if(skipped && coolTicks>0 && !item.isEmpty())
                {
                    HeatComponent after=item.get(HeatComponent.TYPE);
                    if(after!=null)
                    {
                        float afterCapacity=after.capacity(item);
                        if(afterCapacity>0) HeatComponent.setTemperature(item,level,HeatCapability.adjustTemp(after.temperature(item,now),afterCapacity,coolTicks));
                    }
                }
            }
            if(changed) placed.changed();
        }
    }
    static Storage<ItemVariant> storage(FireboxData box,Direction side)
    {
        if(!FireboxConfig.automation() || side==null || side==Direction.UP) return null;
        boolean extract=side==Direction.DOWN; List<SingleStackStorage> slots=new ArrayList<>(); int limit=extract?1:16;
        for(int i=0;i<limit;i++)
        {
            final int slot=i; slots.add(new SingleStackStorage() {
                @Override protected ItemStack getStack() { return box.inventory.getItem(slot); }
                @Override protected void setStack(ItemStack stack) { box.inventory.setItem(slot,stack); }
                @Override protected boolean canInsert(ItemVariant variant) { return !extract && !box.reserved(slot) && Fuel.get(variant.toStack())!=null; }
                @Override protected boolean canExtract(ItemVariant variant) { return extract && !box.reserved(slot); }
                @Override protected int getCapacity(ItemVariant variant) { return 1; }
            });
        }
        return new CombinedStorage<>(slots);
    }
    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in); NonNullList<ItemStack> slots=NonNullList.withSize(16,ItemStack.EMPTY); unresolved=FirepitInventory.load(in,slots);
        for(int i=0;i<16;i++) inventory.getItems().set(i,slots.get(i));
        temperature=in.getFloatOr("temperature",0); burnTemperature=in.getFloatOr("burnTemperature",0);
        burnTicks=in.getIntOr("burnTicks",0); airTicks=in.getIntOr("airTicks",0); heatingCount=in.getIntOr("heatingCount",0);
        lastPlayerTick=in.getLongOr("lastPlayerTick",-1); heatingTimestamp=in.getLongOr("heatingTimestamp",0); needsScan=true;
    }
    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out); ContainerHelper.saveAllItems(out,inventory.getItems()); FirepitInventory.save(out,unresolved);
        out.putFloat("temperature",temperature); out.putFloat("burnTemperature",burnTemperature); out.putInt("burnTicks",burnTicks); out.putInt("airTicks",airTicks);
        out.putInt("heatingCount",heatingCount); out.putLong("lastPlayerTick",lastPlayerTick); out.putLong("heatingTimestamp",heatingTimestamp);
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
    {
        super.preRemoveSideEffects(pos,state); if(!(level instanceof ServerLevel server)) return;
        if(!unresolved.isEmpty())
        {
            ItemStack recovery=new ItemStack(LFC.item("firebox")); recovery.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(Firebox.type,saveCustomOnly(server.registryAccess())));
            Block.popResource(server,pos,recovery); return;
        }
        for(ItemStack item:inventory.getItems()) if(!item.isEmpty()) Block.popResource(server,pos,item.copyAndClear());
    }
}
