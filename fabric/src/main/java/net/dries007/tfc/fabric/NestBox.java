/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayList;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class NestBox extends BaseEntityBlock
{
    private static BlockEntityType<Data> type;
    static void register()
    {
        NestEgg.register();
        Block block=LFC.block("nest_box",NestBox::new);
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("nest_box"),FabricBlockEntityTypeBuilder.create(Data::new,block).build());
        LivestockBrain.registerNest(block);
        ItemStorage.SIDED.registerForBlockEntity(Data::storage,type);
        FlammableBlockRegistry.getDefaultInstance().add(block,30,60);
        NestMenu.register();
        NestConfig.register();
    }
    NestBox(Properties p) { super(p.strength(3f).sound(TFCSounds.THATCH).noOcclusion()); }
    @Override protected net.minecraft.world.level.block.RenderShape getRenderShape(BlockState state) { return net.minecraft.world.level.block.RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context) { return box(2,0,2,14,5,14); }
    @Override protected boolean canSurvive(BlockState state,LevelReader level,BlockPos pos)
    { BlockPos below=pos.below(); BlockState support=level.getBlockState(below); return support.isFaceSturdy(level,below,Direction.UP) || support.is(TagKey.create(Registries.BLOCK,LFC.id("solid_top_face"))); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { BlockState state=defaultBlockState(); return state.canSurvive(context.getLevel(),context.getClickedPos())?state:null; }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction dir,BlockPos neighbor,BlockState next,RandomSource random)
    { return dir==Direction.DOWN && !state.canSurvive(level,pos)?Blocks.AIR.defaultBlockState():super.updateShape(state,level,ticks,pos,dir,neighbor,next,random); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Data(pos,state); }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> actual)
    { return level.isClientSide()?null:createTickerHelper(actual,type,Data::tick); }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    {
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof Data data)
        {
            if (data.unresolved!=null) { player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.fabric.recovery", state.getBlock().getName())); return InteractionResult.FAIL; }
            NestMenu.open(server,data);
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useItemOn(ItemStack item,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    { return useWithoutItem(state,level,pos,player,hit); }
    @Override protected java.util.List<ItemStack> getDrops(BlockState state,LootParams.Builder loot)
    { return loot.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Data data && data.unresolved!=null?java.util.List.of():super.getDrops(state,loot); }

    static final class Data extends BlockEntity
    {
        private boolean loading, warnedHatchFailure, listed;
        private CompoundTag unresolved;
        final SimpleContainer inventory=new SimpleContainer(4) {
            @Override public int getMaxStackSize() { return 1; }
            @Override public int getMaxStackSize(ItemStack item) { return 1; }
            @Override public boolean canPlaceItem(int slot,ItemStack item) { return accepts(item); }
            @Override public void setChanged() { super.setChanged(); if (!loading) changed(); }
        };
        Data(BlockPos pos,BlockState state) { super(type,pos,state); }
        boolean editable() { return unresolved==null; }
        boolean accepts(ItemStack item) { return !item.isEmpty() && item.has(NestEgg.TYPE) && (!(level instanceof ServerLevel server)||!Survival.isRotten(server,item)); }
        boolean hasRoom()
        { if (!editable()) return false; for(int i=0;i<4;i++) if(inventory.getItem(i).isEmpty()) return true; return false; }
        boolean layEgg(ItemStack egg)
        {
            if (!(level instanceof ServerLevel) || !editable() || !accepts(egg)) return false;
            for(int i=0;i<4;i++) if(inventory.getItem(i).isEmpty()) { inventory.setItem(i,egg.copyWithCount(1)); return true; }
            return false;
        }
        private void changed()
        { warnedHatchFailure=false; setChanged(); if (level instanceof ServerLevel server) server.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS); }
        static void tick(Level world,BlockPos pos,BlockState state,Data nest)
        {
            if (!(world instanceof ServerLevel level) || level.getGameTime()%30!=0 || nest.unresolved!=null) return;
            if (!nest.listed) { nest.listed=true; LivestockBrain.listNest(level,pos); }
            if (Seat.sitting(level,pos) instanceof Poultry bird) bird.nesting(level,pos,nest);
            hatch(level,pos,nest);
        }
        static void hatch(ServerLevel level,BlockPos pos,Data nest)
        {
            if (nest.unresolved!=null) return;
            long day=CalendarSystem.now(level).totalDays();
            for(int i=0;i<4;i++)
            {
                ItemStack stack=nest.inventory.getItem(i); NestEgg egg=stack.get(NestEgg.TYPE);
                if (egg==null || !egg.fertilized() || egg.hatchDay()>day || Survival.isRotten(level,stack) || egg.entity().isEmpty()) continue;
                CompoundTag raw=egg.entity().get(); Identifier id=Identifier.tryParse(raw.getStringOr("id",""));
                if (id==null || BuiltInRegistries.ENTITY_TYPE.getOptional(id).isEmpty()) continue;
                try
                {
                    Entity child=EntityType.loadEntityRecursive(raw.copy(),level,new net.minecraft.world.entity.EntitySpawnRequest(EntitySpawnReason.BREEDING,false),EntityProcessor.NOP);
                    if (child!=null)
                    {
                        child.setPos(pos.getX()+.5,pos.getY()+.1,pos.getZ()+.5);
                        if (level.tryAddFreshEntityWithPassengers(child)) nest.inventory.setItem(i,ItemStack.EMPTY);
                    }
                }
                catch (RuntimeException error) { if (!nest.warnedHatchFailure) { LFC.LOGGER.warn("Unable to load saved egg entity at {}; retaining egg",pos,error); nest.warnedHatchFailure=true; } }
            }
        }
        Storage<ItemVariant> storage(Direction side)
        {
            if (side!=Direction.DOWN || !(level instanceof ServerLevel) || unresolved!=null || !NestConfig.automation()) return null;
            var parts=new ArrayList<SingleStackStorage>();
            for(int i=0;i<4;i++) { final int slot=i; parts.add(new SingleStackStorage() {
                @Override protected ItemStack getStack() { return inventory.getItem(slot); }
                @Override protected void setStack(ItemStack value) { inventory.getItems().set(slot,value); }
                @Override protected boolean canInsert(ItemVariant item) { return false; }
                @Override protected boolean canExtract(ItemVariant item) { return unresolved==null; }
                @Override protected int getCapacity(ItemVariant item) { return 1; }
                @Override protected void onFinalCommit() { inventory.setChanged(); }
            }); }
            return new CombinedStorage<>(parts);
        }
        @Override protected void loadAdditional(ValueInput in)
        { super.loadAdditional(in); loading=true; try { unresolved=PotterySavedInventory.load(in,"inventory",inventory.getItems()); } finally { loading=false; } }
        @Override protected void saveAdditional(ValueOutput out)
        { super.saveAdditional(out); if (unresolved!=null) out.store("inventory",CompoundTag.CODEC,unresolved); else ContainerHelper.saveAllItems(out,inventory.getItems()); }
        @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
        @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries) { return saveCustomOnly(registries); }
        @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
        {
            super.preRemoveSideEffects(pos,state);
            if (!(level instanceof ServerLevel server)) return;
            Entity sitter=Seat.sitting(server,pos); if (sitter!=null) sitter.stopRiding();
            if (unresolved!=null)
            { ItemStack recovery=new ItemStack(state.getBlock().asItem()); CompoundTag data=new CompoundTag(); data.put("inventory",unresolved.copy()); recovery.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(type,data)); Block.popResource(server,pos,recovery); }
            else for(ItemStack item:inventory.getItems()) Block.popResource(server,pos,item.copyAndClear());
        }
    }
}
