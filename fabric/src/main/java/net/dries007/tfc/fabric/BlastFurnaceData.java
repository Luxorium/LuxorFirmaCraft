/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.dries007.tfc.fabric.util.data.Fuel;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

final class BlastFurnaceData extends BlockEntity implements BellowsConsumer
{
    private static final long MB=FluidConstants.BUCKET/1000;
    private static long fluidCapacity() { return (long)BlastConfig.get().fluidCapacity()*MB; }
    final SimpleContainer inventory=new SimpleContainer(1) { @Override public void setChanged() { super.setChanged(); BlastFurnaceData.this.setChanged(); } };
    final SimpleContainerData meters=new SimpleContainerData(7);
    final List<ItemStack> inputs=new ArrayList<>(), catalysts=new ArrayList<>(), fuels=new ArrayList<>();
    private RecipeManager lastRecipes;
    private final Tag[] unresolvedQueues=new Tag[3]; private List<CompoundTag> unresolvedInventory=List.of();
    private CompoundTag inputRaw=new CompoundTag(),outputEnvelope=new CompoundTag(),outputRaw=new CompoundTag();
    private Tag invalidInputTag,invalidOutputEnvelope;
    private boolean invalidInput,invalidOutput;
    private FluidVariant inputFluid=FluidVariant.blank(); private long inputAmount;
    private final SingleFluidStorage output=new SingleFluidStorage() {
        @Override protected long getCapacity(FluidVariant variant) { return Math.max(fluidCapacity(),amount); }
        @Override protected void onFinalCommit() { setChanged(); }
    };
    int burnTicks,airTicks,capacity; float temperature,burnTemperature; long lastPlayerTick=-1;
    BlastFurnaceData(BlockPos pos,BlockState state) { super(BlastFurnace.type,pos,state); }
    boolean reserved() { return FirepitInventory.reserved(unresolvedInventory,0); }
    boolean ready()
    { return unresolvedInventory.isEmpty() && !invalidInput && !invalidOutput && unresolvedQueues[0]==null && unresolvedQueues[1]==null && unresolvedQueues[2]==null && inputs.size()==catalysts.size(); }
    @Override public boolean canAcceptAir() { return !reserved() && !inventory.getItem(0).isEmpty(); }
    @Override public void intakeAir(int amount) { if(canAcceptAir()) { airTicks=Math.clamp(airTicks+amount,0,600); setChanged(); } }
    boolean light(ServerLevel level)
    {
        if(!ready()) return false; if(getBlockState().getValue(LIT)) return true;
        if(fuels.isEmpty()) return false; lastPlayerTick=CalendarSystem.playerTicks(level);
        level.setBlockAndUpdate(worldPosition,getBlockState().setValue(LIT,true)); setChanged(); return true;
    }
    boolean extinguish(ServerLevel level)
    {
        if(temperature<=0) return false;
        level.setBlockAndUpdate(worldPosition,getBlockState().setValue(LIT,false)); burnTicks=0; burnTemperature=0; setChanged(); return true;
    }
    static void tick(Level world,BlockPos pos,BlockState state,BlastFurnaceData data)
    {
        if(!(world instanceof ServerLevel level) || !data.ready()) return;
        // Recheck saved inputs before heating them, including on the first tick after a pack reload.
        boolean ejected = false;
        if (data.lastRecipes != level.recipeAccess())
        {
            data.lastRecipes = level.recipeAccess();
            if (!data.validCharge(level))
            {
                data.ejectCharge(level);
                ejected = true;
            }
        }
        long now=CalendarSystem.playerTicks(level),elapsed=data.lastPlayerTick<0?1:Math.max(0,now-data.lastPlayerTick);
        if(ejected || level.getGameTime()%20==0)
        {
            level.sendBlockUpdated(pos,state,state,Block.UPDATE_CLIENTS);
            data.capacity=(int)Math.min(Integer.MAX_VALUE,(long)BlastFurnace.chimney(level,pos)*BlastConfig.get().perLevel());
            boolean excess=data.inputs.size()>data.capacity || data.catalysts.size()>data.capacity || data.fuels.size()>data.capacity;
            data.trim(level,data.inputs,data.capacity); data.trim(level,data.catalysts,data.capacity); data.trim(level,data.fuels,data.capacity);
            if(excess && state.getValue(LIT)) { state=state.setValue(LIT,false); level.setBlockAndUpdate(pos,state); }
            if (!ejected) data.collect(level);
            data.molten(level,state.getValue(LIT));
        }
        boolean lit=state.getValue(LIT); long missed=Math.max(0,elapsed-1);
        while(lit && missed>0)
        {
            int spent=(int)Math.min(missed,Math.max(0,data.burnTicks)); data.burnTicks-=spent; missed-=spent;
            if(data.burnTicks<=0 && !data.consumeFuel() && missed>0)
            { lit=false; data.burnTicks=0; data.burnTemperature=0; for(ItemStack input:data.inputs) HeatComponent.setTemperature(input,level,0); }
        }
        if(lit && elapsed>0)
        {
            if(data.burnTicks>0) data.burnTicks=(int)Math.max(Integer.MIN_VALUE,(long)data.burnTicks-(long)BlastConfig.get().fuelMultiplier()*(data.airTicks>0?2:1));
            if(data.burnTicks<=0 && !data.consumeFuel()) { lit=false; data.burnTicks=0; data.burnTemperature=0; }
        }
        else if(!lit && data.burnTemperature>0) { data.burnTicks=0; data.burnTemperature=0; }
        if(data.airTicks>0)
        {
            if(data.airTicks%20==0 && data.temperature>400 && !data.inventory.getItem(0).isEmpty())
                data.inventory.getItem(0).hurtAndBreak(1,level,null,broken->data.inventory.setItem(0,ItemStack.EMPTY));
            data.airTicks--;
        }
        if(data.temperature>0 || data.burnTemperature>0)
        { data.temperature=HeatCapability.adjustDeviceTemp(data.temperature,data.burnTemperature,data.airTicks,false); data.melt(level); }
        if(data.output.amount>=MB)
        {
            Storage<FluidVariant> below=FluidStorage.SIDED.find(level,pos.below(),Direction.UP);
            if(below!=null) try(Transaction tx=Transaction.openOuter())
            {
                long moved=StorageUtil.move(data.output,below,v->true,MB,tx);
                if(moved==MB) { tx.commit(); DeviceHeat.provide(level,pos.below(),data.temperature); }
            }
        }
        data.lastPlayerTick=now; data.meters.set(0,data.capacity); data.meters.set(1,(int)data.temperature); data.meters.set(2,data.inputs.size());
        data.meters.set(3,data.fuels.size()); data.meters.set(4,(int)Math.min(Integer.MAX_VALUE,data.output.amount/MB));
        data.meters.set(5,(int)Math.min(Integer.MAX_VALUE,(long)BlastConfig.get().perLevel()*BlastConfig.get().maxHeight())); data.meters.set(6,BlastConfig.get().fluidCapacity());
        if(lit!=state.getValue(LIT)) level.setBlockAndUpdate(pos,state.setValue(LIT,lit)); data.setChanged();
    }
    private boolean consumeFuel()
    {
        if(fuels.isEmpty()) return false; ItemStack stack=fuels.removeFirst(); Fuel fuel=Fuel.get(stack);
        if(fuel==null || fuel.duration()<=0) return false;
        burnTicks+=fuel.duration(); burnTemperature=fuel.temperature(); return true;
    }
    private void trim(ServerLevel level,List<ItemStack> stacks,int max)
    { while(stacks.size()>max) Block.popResource(level,worldPosition,stacks.removeLast()); }
    private boolean validCharge(ServerLevel level)
    {
        if (inputs.isEmpty()) return true;
        final BlastRecipe recipe = BlastRecipe.forItem(level, inputs.getFirst()).orElse(null);
        if (recipe == null) return false;
        for (int i = 0; i < inputs.size(); i++)
        {
            if (!recipe.catalyst(catalysts.get(i), level)) return false;
            if (i > 0 && BlastRecipe.forItem(level, inputs.get(i)).filter(recipe::equals).isEmpty()) return false;
        }
        return true;
    }

    private void ejectCharge(ServerLevel level)
    {
        final BlockPos top = worldPosition.above();
        for (List<ItemStack> queue : List.of(inputs, catalysts, fuels))
        {
            for (ItemStack stack : queue)
            {
                final ItemEntity drop = new ItemEntity(level, top.getX() + 0.5, top.getY() + 0.5, top.getZ() + 0.5, stack);
                drop.setDefaultPickUpDelay();
                level.addFreshEntity(drop);
            }
            queue.clear();
        }
        setChanged();
    }

    private void collect(ServerLevel level)
    {
        if(capacity<=0) return;
        BlastRecipe recipe=inputs.isEmpty()?null:BlastRecipe.forItem(level,inputs.getFirst()).orElse(null);
        if (recipe == null && !inputs.isEmpty()) { ejectCharge(level); return; }
        AABB bounds=AABB.encapsulatingFullBlocks(worldPosition,worldPosition.offset(1,BlastFurnace.chimney(level,worldPosition)+2,1));
        List<ItemEntity> found=level.getEntitiesOfClass(ItemEntity.class,bounds,ItemEntity::isAlive);
        if(recipe==null) for(ItemEntity entity:found) { recipe=BlastRecipe.forItem(level,entity.getItem()).orElse(null); if(recipe!=null) break; }
        if(recipe==null) return;
        List<ItemEntity> ores=new ArrayList<>(),flux=new ArrayList<>(),fuel=new ArrayList<>(); int oreCount=0,fluxCount=0,fuelCount=0;
        for(ItemEntity entity:found)
        {
            ItemStack item=entity.getItem();
            if(BlastRecipe.forItem(level,item).filter(recipe::equals).isPresent()) { ores.add(entity); oreCount+=item.getCount(); }
            else if(recipe.catalyst(item,level)) { flux.add(entity); fluxCount+=item.getCount(); }
            else if(item.is(BlastFurnace.FUEL) && Fuel.get(item)!=null) { fuel.add(entity); fuelCount+=item.getCount(); }
        }
        int amount=Math.max(0,Math.min(capacity-inputs.size(),Math.min(oreCount,fluxCount)));
        take(ores,amount,inputs); take(flux,amount,catalysts); take(fuel,Math.max(0,Math.min(capacity-fuels.size(),fuelCount)),fuels);
    }
    private static void take(List<ItemEntity> entities,int count,List<ItemStack> out)
    {
        for(ItemEntity entity:entities)
        {
            ItemStack stack=entity.getItem();
            while(count>0 && !stack.isEmpty()) { out.add(stack.split(1)); count--; }
            if(stack.isEmpty()) entity.discard(); else entity.setItem(stack);
            if(count==0) return;
        }
    }
    private void melt(ServerLevel level)
    {
        long now=CalendarSystem.playerTicks(level); List<FluidVariant> variants=new ArrayList<>(); List<Long> amounts=new ArrayList<>();
        for(int i=inputs.size()-1;i>=0;i--)
        {
            ItemStack item=inputs.get(i); HeatComponent old=item.get(HeatComponent.TYPE); Metals.Heat definition=Metals.heat(item);
            if(old==null && definition==null) continue; float heatCapacity=old!=null?old.capacity(item):definition.capacity();
            if(heatCapacity<=0 || !Float.isFinite(heatCapacity)) continue;
            float current=HeatCapability.addTemp(old==null?0:old.temperature(item,now),heatCapacity,temperature,3);
            item.set(HeatComponent.TYPE,new HeatComponent(old==null?0:old.heatCapacity(),current,now));
            var recipe=level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE,new FirepitHeatingRecipe.Input(item),level).map(h->h.value()).orElse(null);
            if(recipe==null || current<recipe.temperature() || recipe.output().fluid().isEmpty()) continue;
            Identifier id=Identifier.tryParse(recipe.output().fluid()); Fluid fluid=id==null?null:BuiltInRegistries.FLUID.getOptional(id).orElse(null);
            if(fluid==null || fluid==Fluids.EMPTY) continue;
            int amount=recipe.output().amount(); if(recipe.useDurability() && item.isDamageableItem() && item.getMaxDamage()>0)
                amount=(int)(amount*(1f-(float)item.getDamageValue()/item.getMaxDamage()));
            if(amount<=0) continue;
            variants.add(FluidVariant.of(fluid)); amounts.add((long)amount*MB); inputs.remove(i); catalysts.remove(i);
        }
        for(int i=variants.size()-1;i>=0;i--)
        {
            FluidVariant fluid=variants.get(i); long amount=amounts.get(i);
            if(inputFluid.isBlank() || !inputFluid.equals(fluid)) { inputFluid=fluid; inputAmount=amount; }
            else inputAmount=Math.min(Long.MAX_VALUE-amount,inputAmount)+amount;
        }
        if(inputAmount==0 || inputFluid.isBlank()) return;
        BlastRecipe recipe=BlastRecipe.forFluid(level,inputFluid.getFluid()).orElse(null); if(recipe==null) return;
        long unit=(long)recipe.fluid().amount()*MB,ratio=inputAmount/unit; if(ratio<=0) return;
        Identifier id=Identifier.tryParse(recipe.result().id()); Fluid fluid=id==null?null:BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        if(fluid==null || fluid==Fluids.EMPTY) return;
        long produced=Math.min(Long.MAX_VALUE/Math.max(1,recipe.result().amount()*MB),ratio)*(recipe.result().amount()*MB);
        if(output.variant.isBlank() || output.variant.isOf(fluid))
        { long accepted=Math.min(produced,Math.max(0,fluidCapacity()-output.amount)); output.variant=FluidVariant.of(fluid); output.amount+=accepted; }
        inputAmount-=ratio*unit; if(inputAmount==0) inputFluid=FluidVariant.blank();
    }
    private void molten(ServerLevel level,boolean lit)
    {
        int layers=inputs.size()+fuels.size(); layers=layers>0?Math.max(1,(int)Math.min(Integer.MAX_VALUE,4L*layers/(2L*BlastConfig.get().perLevel()))):0;
        for(int y=1;y<=Math.min(BlastConfig.get().maxHeight(),Math.max(0,level.getMaxY()-worldPosition.getY()));y++)
        {
            BlockPos p=worldPosition.above(y); BlockState old=level.getBlockState(p);
            if(layers>0 && (old.isAir() || old.getBlock() instanceof ForgeMolten))
            { int n=Math.min(4,layers); layers-=n; level.setBlockAndUpdate(p,LFC.block("molten").defaultBlockState().setValue(ForgeMolten.LAYERS,n).setValue(LIT,lit)); }
            else if(layers<=0 && old.getBlock() instanceof ForgeMolten) level.setBlockAndUpdate(p,Blocks.AIR.defaultBlockState());
        }
    }
    static Storage<ItemVariant> itemStorage(BlastFurnaceData data,Direction side)
    {
        if(!BlastConfig.get().automation()) return null;
        return new SingleStackStorage() {
            @Override protected ItemStack getStack() { return data.inventory.getItem(0); }
            @Override protected void setStack(ItemStack stack) { data.inventory.setItem(0,stack); }
            @Override protected boolean canInsert(ItemVariant v) { return !data.reserved() && v.toStack().is(BlastFurnace.TUYERES); }
            @Override protected boolean canExtract(ItemVariant v) { return !data.reserved(); }
            @Override protected int getCapacity(ItemVariant v) { return 1; }
        };
    }
    static Storage<FluidVariant> fluidStorage(BlastFurnaceData data,Direction side)
    {
        if(!BlastConfig.get().automation()) return null;
        return new SingleSlotStorage<>() {
            @Override public long insert(FluidVariant v,long n,TransactionContext tx) { return 0; }
            @Override public long extract(FluidVariant v,long n,TransactionContext tx) { return data.ready()?data.output.extract(v,n,tx):0; }
            @Override public boolean isResourceBlank() { return data.output.isResourceBlank(); }
            @Override public FluidVariant getResource() { return data.output.getResource(); }
            @Override public long getAmount() { return data.output.getAmount(); }
            @Override public long getCapacity() { return data.output.getCapacity(); }
        };
    }
    FluidVariant outputVariant() { return output.variant; }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) { return saveCustomOnly(registries); }
    private void readQueue(ValueInput in,String key,List<ItemStack> destination,int index)
    {
        Tag raw=in.read(key,PotteryLegacyComponents.RAW_TAG).orElse(null); if(raw==null) return;
        var decoded=ItemStack.CODEC.listOf().parse(in.lookup().createSerializationContext(NbtOps.INSTANCE),raw).result();
        if(decoded.isEmpty()) unresolvedQueues[index]=raw.copy(); else destination.addAll(decoded.get());
    }
    private void writeQueue(ValueOutput out,String key,List<ItemStack> items,int index)
    { if(unresolvedQueues[index]!=null) out.store(key,PotteryLegacyComponents.RAW_TAG,unresolvedQueues[index]); else out.store(key,ItemStack.CODEC.listOf(),items); }
    private FluidVariant readFluid(CompoundTag raw)
    {
        if(raw.isEmpty()) return FluidVariant.blank();
        Identifier id=Identifier.tryParse(raw.getStringOr("id","")); int amount=raw.getIntOr("amount",-1);
        Fluid fluid=id==null?null:BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        return fluid==null || fluid==Fluids.EMPTY || amount<=0 || raw.contains("components") ? null : FluidVariant.of(fluid);
    }
    @Override protected void loadAdditional(ValueInput in)
    {
        lastRecipes = null;
        super.loadAdditional(in); inputs.clear(); catalysts.clear(); fuels.clear(); java.util.Arrays.fill(unresolvedQueues,null);
        invalidInputTag=null; invalidOutputEnvelope=null;
        readQueue(in,"inputStacks",inputs,0); readQueue(in,"catalystStacks",catalysts,1); readQueue(in,"fuelStacks",fuels,2);
        NonNullList<ItemStack> slots=NonNullList.withSize(1,ItemStack.EMPTY); unresolvedInventory=FirepitInventory.load(in,slots); inventory.getItems().set(0,slots.getFirst());
        Tag inputTag=in.read("inputFluid",PotteryLegacyComponents.RAW_TAG).orElse(null);
        if(inputTag!=null && !(inputTag instanceof CompoundTag)) invalidInputTag=inputTag.copy();
        inputRaw=inputTag instanceof CompoundTag compound ? compound.copy() : new CompoundTag(); FluidVariant input=readFluid(inputRaw);
        invalidInput=input==null || invalidInputTag!=null;
        if(input!=null)
        {
            inputFluid=input; inputAmount=input.isBlank()?0:inputRaw.getLongOr("fabric_droplets",(long)inputRaw.getIntOr("amount",0)*MB);
            if(!input.isBlank() && (inputAmount<=0 || (inputAmount-1)/MB+1!=inputRaw.getIntOr("amount",-1))) invalidInput=true;
        }
        Tag outputTag=in.read("outputFluidTank",PotteryLegacyComponents.RAW_TAG).orElse(null);
        if(outputTag!=null && !(outputTag instanceof CompoundTag)) invalidOutputEnvelope=outputTag.copy();
        outputEnvelope=outputTag instanceof CompoundTag compound ? compound.copy() : new CompoundTag(); outputRaw=outputEnvelope.getCompoundOrEmpty("Fluid").copy();
        if(outputEnvelope.contains("Fluid") && !(outputEnvelope.get("Fluid") instanceof CompoundTag)) invalidOutputEnvelope=outputEnvelope.copy();
        if(outputRaw.isEmpty() && outputEnvelope.contains("FluidName")) { outputRaw.putString("id",outputEnvelope.getStringOr("FluidName","")); outputRaw.putInt("amount",outputEnvelope.getIntOr("Amount",0)); }
        FluidVariant result=readFluid(outputRaw); invalidOutput=result==null || invalidOutputEnvelope!=null;
        if(result!=null)
        {
            output.variant=result; output.amount=result.isBlank()?0:outputRaw.getLongOr("fabric_droplets",(long)outputRaw.getIntOr("amount",0)*MB);
            if(!result.isBlank() && (output.amount<=0 || (output.amount-1)/MB+1!=outputRaw.getIntOr("amount",-1))) invalidOutput=true;
        }
        temperature=in.getFloatOr("temperature",0); burnTemperature=in.getFloatOr("burnTemperature",0); burnTicks=in.getIntOr("burnTicks",0); airTicks=in.getIntOr("airTicks",0); lastPlayerTick=in.getLongOr("lastPlayerTick",-1);
    }
    private static CompoundTag encodeFluid(CompoundTag previous,FluidVariant fluid,long amount)
    {
        CompoundTag out=previous.copy(); out.remove("id"); out.remove("amount"); out.remove("fabric_droplets");
        if(!fluid.isBlank() && amount>0) { out.putString("id",BuiltInRegistries.FLUID.getKey(fluid.getFluid()).toString()); out.putInt("amount",(int)Math.min(Integer.MAX_VALUE,(amount-1)/MB+1)); out.putLong("fabric_droplets",amount); }
        return out;
    }
    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out); ContainerHelper.saveAllItems(out,inventory.getItems()); FirepitInventory.save(out,unresolvedInventory);
        writeQueue(out,"inputStacks",inputs,0); writeQueue(out,"catalystStacks",catalysts,1); writeQueue(out,"fuelStacks",fuels,2);
        if(invalidInputTag!=null) out.store("inputFluid",PotteryLegacyComponents.RAW_TAG,invalidInputTag);
        else out.store("inputFluid",CompoundTag.CODEC,invalidInput?inputRaw:encodeFluid(inputRaw,inputFluid,inputAmount));
        CompoundTag envelope=outputEnvelope.copy(); envelope.remove("FluidName"); envelope.remove("Amount");
        CompoundTag fluid=invalidOutput?outputRaw:encodeFluid(outputRaw,output.variant,output.amount); if(fluid.isEmpty()) envelope.remove("Fluid"); else envelope.put("Fluid",fluid);
        if(invalidOutputEnvelope!=null) out.store("outputFluidTank",PotteryLegacyComponents.RAW_TAG,invalidOutputEnvelope);
        else out.store("outputFluidTank",CompoundTag.CODEC,envelope); out.putFloat("temperature",temperature); out.putFloat("burnTemperature",burnTemperature);
        out.putInt("burnTicks",burnTicks); out.putInt("airTicks",airTicks); out.putLong("lastPlayerTick",lastPlayerTick);
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
    {
        super.preRemoveSideEffects(pos,state); if(!(level instanceof ServerLevel server)) return;
        for(int y=1;y<=Math.min(BlastConfig.get().maxHeight(),Math.max(0,server.getMaxY()-pos.getY()));y++) if(server.getBlockState(pos.above(y)).getBlock() instanceof ForgeMolten) server.removeBlock(pos.above(y),false);
        if(!ready() || !unresolvedInventory.isEmpty())
        {
            ItemStack recovery=new ItemStack(LFC.item("blast_furnace")); recovery.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(BlastFurnace.type,saveCustomOnly(server.registryAccess()))); Block.popResource(server,pos,recovery); return;
        }
        for(ItemStack item:inventory.getItems()) if(!item.isEmpty()) Block.popResource(server,pos,item.copyAndClear());
        for(List<ItemStack> queue:List.of(inputs,catalysts,fuels)) for(ItemStack item:queue) if(!item.isEmpty()) Block.popResource(server,pos.above(),item.copyAndClear());
    }
}
