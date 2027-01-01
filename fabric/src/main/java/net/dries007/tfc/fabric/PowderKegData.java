/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

final class PowderKegData extends BlockEntity implements WorldlyContainer
{
    final NonNullList<ItemStack> items=NonNullList.withSize(12,ItemStack.EMPTY);
    private CompoundTag pendingInventory;
    private Tag pendingContents;
    private Component customName;
    private String loot=""; private long lootSeed;
    int fuse=-1; private Entity igniter; private boolean exploding;
    PowderKegData(BlockPos pos,BlockState state) {super(PowderKeg.type,pos,state);}
    boolean sealed() {return getBlockState().getValue(PowderKeg.SEALED);}
    boolean ready() {
        if(level==null || pendingInventory!=null || !loot.isEmpty()) return false;
        if(pendingContents!=null) {
            var decoded=PotteryLegacyComponents.decodeContents(pendingContents,level.registryAccess());
            if(decoded.isEmpty() || decoded.get().items().size()>items.size()) return false;
            items.clear(); for(int i=0;i<decoded.get().items().size();i++) items.set(i,decoded.get().items().get(i).copy());
            pendingContents=null; setChanged();
        }
        return true;
    }
    Component name() {return customName==null?Component.translatable("tfc.block_entity.powderkeg"):customName;}
    void changed() {setChanged(); if(level instanceof ServerLevel) level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_ALL);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {return saveCustomOnly(registries);}
    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input); pendingInventory=PotterySavedInventory.load(input,"inventory",items);
        pendingContents=input.read("tfcPendingContents",PotteryLegacyComponents.RAW_TAG).orElse(null);
        customName=BlockEntity.parseCustomNameSafe(input,"CustomName"); loot=input.getStringOr("LootTable","");lootSeed=input.getLongOr("LootTableSeed",0);
        fuse=input.getIntOr("fuse",getBlockState().getValue(PowderKeg.LIT)?PowderKegConfig.fuse():-1);
    }
    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if(pendingInventory!=null) output.store("inventory",CompoundTag.CODEC,pendingInventory);
        else {var inventory=output.child("inventory"); inventory.putInt("Size",12); ContainerHelper.saveAllItems(inventory,items);}
        if(pendingContents!=null) output.store("tfcPendingContents",PotteryLegacyComponents.RAW_TAG,pendingContents);
        if(customName!=null) output.store("CustomName",ComponentSerialization.CODEC,customName);
        if(!loot.isEmpty()) {output.putString("LootTable",loot);if(lootSeed!=0) output.putLong("LootTableSeed",lootSeed);}
        output.putInt("fuse",fuse);
    }
    @Override protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components); customName=components.get(DataComponents.CUSTOM_NAME);
        Tag contents=components.get(PotteryLegacyComponents.CONTENTS);
        if(contents!=null) pendingContents=contents.copy();
        else {ItemContainerContents container=components.get(DataComponents.CONTAINER); if(container!=null) container.copyInto(items);}
    }
    @Override protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder); if(customName!=null) builder.set(DataComponents.CUSTOM_NAME,customName);
        if(sealed() && level!=null) builder.set(PotteryLegacyComponents.CONTENTS,pendingContents!=null?pendingContents.copy():PotteryLegacyComponents.encodeContents(items,level.registryAccess()));
    }
    void saveToDrop(ItemStack stack,BlockState state) {
        if(level==null) return; if(customName!=null) stack.set(DataComponents.CUSTOM_NAME,customName);
        if(pendingInventory!=null || !loot.isEmpty()) {
            var out=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,level.registryAccess()); saveCustomOnly(out);
            stack.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(PowderKeg.type,out.buildResult()));
        }
        if(state.getValue(PowderKeg.SEALED) || pendingContents!=null) stack.set(PotteryLegacyComponents.CONTENTS,
            pendingContents!=null?pendingContents.copy():pendingInventory!=null?new net.minecraft.nbt.ListTag():PotteryLegacyComponents.encodeContents(items,level.registryAccess()));
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state) {
        // A sealed inventory travels in the drop, never through Container's default spill.
        if(!(level instanceof ServerLevel) || exploding || state.getValue(PowderKeg.SEALED) || !ready()) return;
        for(ItemStack stack:items) if(!stack.isEmpty()) Block.popResource(level,pos,stack.copyAndClear());
    }
    void seal(ServerLevel level,boolean sealed) {
        if(!ready()) return; BlockState state=getBlockState();
        if(!sealed && state.getValue(PowderKeg.LIT)) setLit(level,false,null);
        level.setBlockAndUpdate(worldPosition,getBlockState().setValue(PowderKeg.SEALED,sealed)); changed();
        if(sealed && level.hasNeighborSignal(worldPosition)) setLit(level,true,null);
    }
    boolean setLit(ServerLevel level,boolean lit,Entity source) {
        if(!ready()) return false;
        if(lit && !PowderKegConfig.enabled()) {if(source instanceof Player p) p.sendOverlayMessage(Component.translatable("tfc.tooltip.powderkeg.disabled"));return false;}
        fuse=lit?PowderKegConfig.fuse():-1; igniter=lit?source:null;
        level.setBlockAndUpdate(worldPosition,getBlockState().setValue(PowderKeg.LIT,lit));
        level.playSound(null,worldPosition,lit?SoundEvents.TNT_PRIMED:SoundEvents.FIRE_EXTINGUISH,SoundSource.BLOCKS,1,1); if(!lit) level.playSound(null,worldPosition,net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getValue(LFC.id("item.cool")),SoundSource.BLOCKS,1,1); changed();
        if(lit && source instanceof net.minecraft.server.level.ServerPlayer player && strength()>=64) StoneAdvancements.generic(player,"full_powderkeg");
        return true;
    }
    int strength() {return PowderKeg.strength(items.stream().mapToInt(ItemStack::getCount).sum());}
    static void tick(Level level,BlockPos pos,BlockState state,PowderKegData data) {
        if(!(level instanceof ServerLevel server) || !state.getValue(PowderKeg.LIT) || !data.ready()) return;
        if(--data.fuse<=0) {
            int strength=data.strength(); Entity igniter=data.igniter; data.exploding=true; server.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            PowderKeg.explode(server,igniter,new Vec3(pos.getX(),pos.getY(),pos.getZ()),strength);
        } else data.setChanged();
    }
    @Override public int getContainerSize() {return items.size();}
    @Override public boolean isEmpty() {return items.stream().allMatch(ItemStack::isEmpty);}
    @Override public ItemStack getItem(int slot) {return items.get(slot);}
    @Override public ItemStack removeItem(int slot,int amount) {if(!ready() || sealed()) return ItemStack.EMPTY;ItemStack result=ContainerHelper.removeItem(items,slot,amount); if(!result.isEmpty()) changed();return result;}
    @Override public ItemStack removeItemNoUpdate(int slot) {return !ready() || sealed()?ItemStack.EMPTY:ContainerHelper.takeItem(items,slot);}
    @Override public void setItem(int slot,ItemStack stack) {if(!ready() || sealed()) return;items.set(slot,stack);changed();}
    @Override public void clearContent() {if(ready() && !sealed()) {items.clear();changed();}}
    @Override public boolean stillValid(Player player) {return Container.stillValidBlockEntity(this,player);}
    @Override public boolean canPlaceItem(int slot,ItemStack stack) {return ready() && !sealed() && stack.is(PowderKeg.FUEL);}
    @Override public boolean canTakeItem(Container target,int slot,ItemStack stack) {return ready() && !sealed();}
    @Override public int[] getSlotsForFace(Direction side) {return side==Direction.UP?new int[]{0,1,2,3,4,5,6,7,8,9,10,11}:new int[0];}
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack stack,Direction side) {return side==Direction.UP && canPlaceItem(slot,stack);}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side) {return false;}
}
