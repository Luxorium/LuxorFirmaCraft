/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.material.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

final class MoldTable extends BaseEntityBlock
{
    static final TagKey<net.minecraft.world.item.Item> MOLDS = TagKey.create(Registries.ITEM,LFC.id("usable_in_mold_table"));
    static BlockEntityType<Data> TYPE;
    static void register()
    {
        Block block=LFC.block("mold_table",MoldTable::new);
        TYPE=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("mold_table"),FabricBlockEntityTypeBuilder.create(Data::new,block).build());
        ItemStorage.SIDED.registerForBlockEntity((data,side)->ContainerStorage.of(data,side),TYPE);
        FluidStorage.SIDED.registerForBlockEntity(Data::fluid,TYPE);
    }
    MoldTable(Properties p) { super(p.strength(3f)); registerDefaultState(defaultBlockState().setValue(PipeBlock.NORTH,false).setValue(PipeBlock.EAST,false).setValue(PipeBlock.SOUTH,false).setValue(PipeBlock.WEST,false)); }
    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params)
    {
        // The block entity always drops a single recovery item for unreadable saves.
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Data data && (!data.unresolved.isEmpty() || data.pendingFlow != null))
            return List.of();
        return super.getDrops(state, params);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(PipeBlock.NORTH,PipeBlock.EAST,PipeBlock.SOUTH,PipeBlock.WEST); }
    private BlockState connections(LevelReader level,BlockPos pos,BlockState state)
    { for(Direction d:Direction.Plane.HORIZONTAL) { BlockPos adjacent=pos.relative(d); if(level.hasChunkAt(adjacent)) state=state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),level.getBlockState(adjacent).getBlock() instanceof CastingChannel); } return state; }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) { return connections(c.getLevel(),c.getClickedPos(),defaultBlockState()); }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction d,BlockPos other,BlockState neighbor,RandomSource random) { return connections(level,pos,state); }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) { return box(0,0,0,16,5,16); }
    @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s) { return new Data(p,s); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t) { return l.isClientSide()?null:createTickerHelper(t,TYPE,Data::tick); }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit) { return interact(l,p,player,ItemStack.EMPTY); }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState s,Level l,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit) { return hand==InteractionHand.MAIN_HAND?interact(l,p,player,stack):InteractionResult.PASS; }
    private InteractionResult interact(Level l,BlockPos p,Player player,ItemStack held)
    {
        if (!(l instanceof ServerLevel) || !(l.getBlockEntity(p) instanceof Data data)) return InteractionResult.SUCCESS;
        if (!data.unresolved.isEmpty() || data.pendingFlow!=null) return InteractionResult.CONSUME;
        if (player.isShiftKeyDown() || data.items.get(0).isEmpty())
        {
            if (!data.items.get(0).isEmpty())
            {
                ItemStack old=data.items.set(0,ItemStack.EMPTY), product=data.items.set(1,ItemStack.EMPTY);
                if (!held.isEmpty() && data.canPlaceItem(0,held)) data.items.set(0,held.consumeAndReturn(1,player));
                player.getInventory().placeItemBackInInventory(old,Prediction.SERVER_ONLY);
                if(!product.isEmpty()) player.getInventory().placeItemBackInInventory(product,Prediction.SERVER_ONLY);
                data.finish(); data.changed(); return InteractionResult.SUCCESS;
            }
            if (!held.isEmpty() && data.canPlaceItem(0,held)) { data.items.set(0,held.consumeAndReturn(1,player)); data.changed(); return InteractionResult.SUCCESS; }
        }
        else if (!data.items.get(1).isEmpty())
        { player.getInventory().placeItemBackInInventory(data.items.set(1,ItemStack.EMPTY),Prediction.SERVER_ONLY); data.changed(); return InteractionResult.SUCCESS; }
        return InteractionResult.PASS;
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState s) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState s,Level l,BlockPos p,Direction side)
    {
        if (!(l.getBlockEntity(p) instanceof Data d)) return 0;
        if (!d.items.get(1).isEmpty()) return 15;
        ItemStack stack=d.items.get(0); if (!(stack.getItem() instanceof MoldItem)) return 0;
        Casting.Charge charge=stack.get(Casting.METAL); return charge==null?1:1 + (int) Math.min(13L, 13L * charge.amount() / Math.max(1, Casting.moldCapacity(stack)));
    }
    static final class Data extends BlockEntity implements WorldlyContainer,BellowsConsumer
    {
        final NonNullList<ItemStack> items=NonNullList.withSize(2,ItemStack.EMPTY);
        List<CompoundTag> unresolved=List.of();
        BlockPos source;
        List<BlockPos> route=List.of();
        String fluid="";
        CompoundTag pendingFlow;
        private final net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant<List<ItemStack>> fluidChanges =
            new net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant<>() {
                @Override protected List<ItemStack> createSnapshot(){return items.stream().map(ItemStack::copy).toList();}
                @Override protected void readSnapshot(List<ItemStack> snapshot){for(int i=0;i<items.size();i++)items.set(i,snapshot.get(i));}
                @Override protected void onFinalCommit(){changed();}
            };
        Data(BlockPos p,BlockState s) { super(TYPE,p,s); }
        void changed() { setChanged(); if(level instanceof ServerLevel) { level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_ALL); level.updateNeighbourForOutputSignal(worldPosition,getBlockState().getBlock()); } }
        @Override public void intakeAir(int amount)
        {
            if (!(level instanceof ServerLevel server) || !unresolved.isEmpty()) return;
            ItemStack item=items.get(0); Casting.Charge c=item.get(Casting.METAL);
            if (c != null)
            {
                float cooled = Math.max(0, c.temperature(level, level.getGameTime(), false) - amount / 4f);
                HeatComponent.setTemperature(item, level, cooled);
                changed();
            }
            else { HeatComponent heat=item.get(HeatComponent.TYPE); if(heat!=null) { HeatComponent.setTemperature(item,level,Math.max(0,heat.temperature(item,CalendarSystem.playerTicks(server))-amount/4f)); changed(); } }
        }
        static void tick(Level world,BlockPos pos,BlockState state,Data data)
        {
            if (!(world instanceof ServerLevel level) || !data.unresolved.isEmpty()) return;
            if (data.pendingFlow!=null) { CastingChannel.restore(level,data); if(data.pendingFlow!=null)return; }
            ItemStack mold=data.items.get(0);
            if(mold.getCount()>1) { data.finish(); return; }
            if(mold.getItem() instanceof MoldItem)
            { boolean legacy=MoldItem.hasLegacyFluid(mold); if(!MoldItem.migrate(mold,level))return; if(legacy)data.changed(); }
            if (!data.items.get(1).isEmpty()) { data.finish(); return; }
            if(data.source!=null && level.getGameTime()%2==0) data.pull(level);
            mold=data.items.get(0); Casting.Charge c=mold.get(Casting.METAL);
            if(c!=null && !c.molten(level,level.getGameTime(),false))
            {
                Casting.Recipe recipe=Casting.recipe(level,mold,c.metal(level));
                if(recipe!=null && recipe.amount()==c.amount())
                {
                    ItemStack result=recipe.assemble(mold,level);
                    if(!result.isEmpty()) Casting.heatResult(result,level,c.temperature(level,level.getGameTime(),false));
                    data.items.set(1,result); mold.remove(Casting.METAL);
                    Casting.storePotteryHeat(mold,level,c.temperature(level,level.getGameTime(),false));
                    if(!result.isEmpty()) data.finish();
                    data.changed();
                }
            }
        }
        void pull(ServerLevel level)
        {
            if (!level.hasChunkAt(source) || route.stream().anyMatch(p -> !level.hasChunkAt(p))) return;
            if (!(level.getBlockEntity(source) instanceof CrucibleData crucible) || !CastingChannel.validRoute(level,source,route,worldPosition)) { finish(); return; }
            // Automation can be disabled after a route has already been saved.
            final Storage<FluidVariant> storage = crucible.storage(Direction.NORTH);
            if (storage == null || !crucible.ready() || !crucible.isMolten()) { finish(); return; }
            FluidVariant variant=FluidVariant.blank();
            for(StorageView<FluidVariant> view:storage) if(!view.isResourceBlank()) { variant=view.getResource(); break; }
            if(variant.isBlank() || !BuiltInRegistries.FLUID.getKey(variant.getFluid()).toString().equals(fluid)) { finish(); return; }
            String key=MetalAlloy.fluidKey(BuiltInRegistries.FLUID.getKey(variant.getFluid()));
            ItemStack filled=Casting.fill(items.get(0),key,1,crucible.temperature(),level);
            if(filled.isEmpty()) { finish(); return; }
            try(Transaction tx=Transaction.openOuter())
            {
                if(storage.extract(variant,FluidConstants.BUCKET/1000,tx)!=FluidConstants.BUCKET/1000) { finish(); return; }
                tx.commit();
            }
            HeatComponent.setTemperature(filled, level, crucible.temperature());
            items.set(0, filled);
            CastingChannel.damage(level, source, route, worldPosition);
            changed();
        }
        void finish() { if(source==null)return; if(level instanceof ServerLevel server) CastingChannel.release(server,route); source=null; route=List.of(); fluid=""; changed(); }
        Storage<FluidVariant> fluid(Direction side)
        {
            if(side==Direction.DOWN || !unresolved.isEmpty() || pendingFlow!=null) return Storage.empty();
            final var ctx=ContainerItemContext.ofSingleSlot(ContainerStorage.of(this,null).getSlot(0));
            final Storage<FluidVariant> found=ctx.find(FluidStorage.ITEM);
            final Storage<FluidVariant> storage=found==null?Storage.empty():found;
            return new Storage<>() {
                @Override public long insert(FluidVariant resource,long max,net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext tx)
                {
                    net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions.notBlankNotNegative(resource,max);
                    if(!(level instanceof ServerLevel server) || !unresolved.isEmpty() || max==0)return 0;
                    int slot=items.get(1).isEmpty()?0:1; ItemStack stack=items.get(slot);
                    if(!stack.isEmpty())
                    {
                        ItemStack candidate=stack.copy(); Casting.Charge charge=candidate.get(Casting.METAL);
                        if(charge!=null) candidate.set(HeatComponent.TYPE,new HeatComponent(charge.capacity(level,false),charge.temperature(level,level.getGameTime(),false),CalendarSystem.playerTicks(server)));
                        BarrelRecipes.Recipe recipe=BarrelRecipes.findInstant(candidate,resource,max,server);
                        if(recipe!=null && recipe.inputFluid()>0)
                        {
                            long count=max/recipe.inputFluid();
                            if(recipe.inputItems()>0)count=Math.min(count,stack.getCount()/recipe.inputItems());
                            if(count<=0)return 0;
                            ItemStack result=recipe.outputItem()==null?ItemStack.EMPTY:recipe.outputItem().apply(candidate,server);
                            if(!result.isEmpty())
                            {
                                long total=count*result.getCount();if(total>result.getMaxStackSize())return 0;result.setCount((int)total);
                                Casting.Charge after=result.get(Casting.METAL); HeatComponent resultHeat=result.get(HeatComponent.TYPE);
                                if(after!=null && resultHeat!=null) result.set(Casting.METAL,Casting.Charge.at(level, after.alloy(),resultHeat.temperature(result,CalendarSystem.playerTicks(server)),level.getGameTime()));
                            }
                            fluidChanges.updateSnapshots(tx);items.set(slot,result);return count*recipe.inputFluid();
                        }
                    }
                    return slot==0?storage.insert(resource,max,tx):0;
                }
                @Override public long extract(FluidVariant resource,long max,net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext tx){return 0;}
                @Override public java.util.Iterator<StorageView<FluidVariant>> iterator()
                {
                    java.util.List<StorageView<FluidVariant>> views=new java.util.ArrayList<>();
                    for(StorageView<FluidVariant> view:storage) views.add(new StorageView<>() {
                        @Override public long extract(FluidVariant resource,long max,net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext tx){return 0;}
                        @Override public boolean isResourceBlank(){return view.isResourceBlank();}
                        @Override public FluidVariant getResource(){return view.getResource();}
                        @Override public long getAmount(){return view.getAmount();}
                        @Override public long getCapacity(){return view.getCapacity();}
                    });
                    return views.iterator();
                }
            };
        }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
        @Override public CompoundTag getUpdateTag(HolderGetter.Provider p) { return saveCustomOnly(p); }
        @Override protected void loadAdditional(ValueInput in)
        {
            super.loadAdditional(in); items.clear(); unresolved=FirepitInventory.load(in,items);
            source=null; route=List.of(); fluid=""; pendingFlow=null;
            if(in.getBooleanOr("lfcFlow",false))
            {
                var list=in.read("lfcRoute",com.mojang.serialization.Codec.LONG.listOf());
                if(list.isPresent() && !list.get().isEmpty() && list.get().size()<=4096)
                { source=BlockPos.of(in.getLongOr("sourcePosition",0)); route=list.get().stream().map(BlockPos::of).toList(); fluid=in.getStringOr("fluid",""); }
                else
                {
                    pendingFlow=in.read("lfcFlowRaw",CompoundTag.CODEC).orElseGet(CompoundTag::new);
                    if(pendingFlow.isEmpty()) { pendingFlow.putLong("sourcePosition",in.getLongOr("sourcePosition",0)); pendingFlow.putString("fluid",in.getStringOr("fluid","")); }
                }
            }
            else if(in.contains("sourcePosition"))
            { pendingFlow=new CompoundTag(); pendingFlow.putLong("sourcePosition",in.getLongOr("sourcePosition",0)); pendingFlow.putInt("flowSource",in.getIntOr("flowSource",99)); pendingFlow.putInt("flowSourceDistance",in.getIntOr("flowSourceDistance",1)); pendingFlow.putString("fluid",in.getStringOr("fluid","")); }
        }
        @Override protected void saveAdditional(ValueOutput out)
        {
            super.saveAdditional(out); ContainerHelper.saveAllItems(out,items); FirepitInventory.save(out,unresolved);
            if(source!=null) { out.putBoolean("lfcFlow",true); out.putLong("sourcePosition",source.asLong()); out.putString("fluid",fluid); out.store("lfcRoute",com.mojang.serialization.Codec.LONG.listOf(),route.stream().map(BlockPos::asLong).toList()); }
            if(pendingFlow!=null) { out.putBoolean("lfcFlow",true); out.store("lfcFlowRaw",CompoundTag.CODEC,pendingFlow); }
        }
        @Override public void preRemoveSideEffects(BlockPos p,BlockState s)
        {
            super.preRemoveSideEffects(p,s); if(!(level instanceof ServerLevel))return; finish();
            if(!unresolved.isEmpty() || pendingFlow!=null) { ItemStack recovery=new ItemStack(LFC.item("mold_table")); CompoundTag raw=FirepitInventory.salvage(unresolved); if(pendingFlow!=null) { raw.putBoolean("lfcFlow",true);raw.put("lfcFlowRaw",pendingFlow.copy()); } recovery.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(TYPE,raw)); Block.popResource(level,p,recovery); }
            for(ItemStack stack:items) if(!stack.isEmpty()) Block.popResource(level,p,stack.copyAndClear());
        }
        @Override public int getContainerSize(){return 2;} @Override public boolean isEmpty(){return items.stream().allMatch(ItemStack::isEmpty);} @Override public ItemStack getItem(int slot){return items.get(slot);}
        @Override public ItemStack removeItem(int slot,int amount){if(!unresolved.isEmpty() || pendingFlow!=null)return ItemStack.EMPTY;ItemStack result=ContainerHelper.removeItem(items,slot,amount);if(!result.isEmpty())changed();return result;}
        @Override public ItemStack removeItemNoUpdate(int slot){return !unresolved.isEmpty() || pendingFlow!=null?ItemStack.EMPTY:ContainerHelper.takeItem(items,slot);} @Override public void setItem(int slot,ItemStack item){if(!unresolved.isEmpty() || pendingFlow!=null)return;items.set(slot,item);changed();}
        @Override public void clearContent(){if(!unresolved.isEmpty() || pendingFlow!=null)return;items.clear();changed();} @Override public boolean stillValid(Player p){return Container.stillValidBlockEntity(this,p);}
        @Override public int getMaxStackSize(){return 1;} @Override public boolean canPlaceItem(int slot,ItemStack item){return unresolved.isEmpty() && pendingFlow==null && slot==0 && item.is(MOLDS);}
        @Override public boolean canTakeItem(Container target,int slot,ItemStack item){return unresolved.isEmpty() && pendingFlow==null;}
        @Override public int[] getSlotsForFace(Direction d){return d==Direction.UP?new int[]{0}:d==Direction.DOWN?new int[]{1}:new int[0];}
        @Override public boolean canPlaceItemThroughFace(int slot,ItemStack item,Direction d){return d==Direction.UP && canPlaceItem(slot,item);}
        @Override public boolean canTakeItemThroughFace(int slot,ItemStack item,Direction d){return d==Direction.DOWN && slot==1 && unresolved.isEmpty() && pendingFlow==null;}
    }
}
