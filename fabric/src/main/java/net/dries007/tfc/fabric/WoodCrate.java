/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.dries007.tfc.fabric.common.component.size.ItemSizeManager;
import net.dries007.tfc.fabric.common.component.size.Size;

final class WoodCrate extends Block implements EntityBlock
{
    static BlockEntityType<Data> type;
    static void register(Iterable<String> species)
    {
        List<Block> blocks=new ArrayList<>();
        for(String wood:species) blocks.add(LFC.block("wood/crate/"+wood,WoodCrate::new));
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,LFC.id("crate"),FabricBlockEntityTypeBuilder.create(Data::new,blocks.toArray(Block[]::new)).build());
        ItemStorage.SIDED.registerForBlockEntity(Data::storage,type);
    }
    private WoodCrate(Properties p) { super(p.mapColor(MapColor.WOOD).strength(9).sound(BlockSoundSets.WOOD).noOcclusion().ignitedByLava()); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Data(pos,state); }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state,Level level,BlockPos pos,Direction side)
    { return level.getBlockEntity(pos) instanceof Data data && !data.blocked() ? AbstractContainerMenu.getRedstoneSignalFromContainer(data.inventory) : 0; }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit)
    { return interact(level,pos,player,InteractionHand.MAIN_HAND); }
    @Override protected InteractionResult useItemOn(ItemStack held,BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit)
    { return interact(level,pos,player,hand); }
    private static InteractionResult interact(Level level,BlockPos pos,Player player,InteractionHand hand)
    {
        if(!player.mayBuild()) return InteractionResult.PASS;
        if(!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof Data data)) return InteractionResult.SUCCESS;
        if(data.blocked()) { player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("tfc.fabric.recovery", level.getBlockState(pos).getBlock().getName())); return InteractionResult.CONSUME; }
        ItemStack held=player.getItemInHand(hand);
        if(held.isEmpty())
        {
            boolean doubleClick=server.getGameTime()-data.lastClick<=10;
            if(doubleClick)
            {
                data.lastClick=Long.MIN_VALUE/2;
                var inventory=player.getInventory();
                for(int i=0;i<inventory.getContainerSize();i++) data.insert(inventory.getItem(i));
                inventory.setChanged();
            }
            else if(player.isShiftKeyDown())
            {
                for(int i=0;i<36;i++) { ItemStack item=data.inventory.removeItemNoUpdate(i); if(!item.isEmpty()) player.getInventory().placeItemBackInInventory(item,Prediction.SERVER_ONLY); }
                data.changed();
            }
            else
            {
                ItemStack extracted=ItemStack.EMPTY;
                for(int i=0;i<36;i++)
                {
                    ItemStack current=data.inventory.getItem(i);
                    if(current.isEmpty() || (!extracted.isEmpty() && !ItemStack.isSameItemSameComponents(extracted,current))) continue;
                    int remaining=current.getMaxStackSize()-extracted.getCount(); if(remaining<=0) break;
                    ItemStack part=data.inventory.removeItem(i,remaining);
                    if(extracted.isEmpty()) extracted=part; else extracted.grow(part.getCount());
                }
                if(!extracted.isEmpty()) player.getInventory().placeItemBackInInventory(extracted,Prediction.SERVER_ONLY);
                data.changed();
            }
            (doubleClick ? SoundEvents.WOOD.placeSound() : SoundEvents.WOOD.hitSound()).ifPresent(sound -> level.playSound(null,pos,sound,SoundSource.BLOCKS,1,1)); return InteractionResult.SUCCESS;
        }
        if(!data.valid(held)) return InteractionResult.PASS;
        data.insert(held); data.lastClick=server.getGameTime();
        SoundEvents.WOOD.placeSound().ifPresent(sound -> level.playSound(null,pos,sound,SoundSource.BLOCKS,1,1)); return InteractionResult.SUCCESS;
    }
    @Override protected List<ItemStack> getDrops(BlockState state,LootParams.Builder params)
    {
        List<ItemStack> drops=super.getDrops(state,params);
        if(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof Data data && data.blocked() && data.getLevel()!=null)
            for(ItemStack stack:drops) if(stack.is(asItem()))
            {
                var output=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,data.getLevel().registryAccess()); data.saveCustomOnly(output);
                stack.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(type,output.buildResult()));
            }
        return drops;
    }
    static final class Data extends BlockEntity
    {
        final SimpleContainer inventory=new SimpleContainer(36) { @Override public void setChanged() { super.setChanged(); Data.this.changed(); } };
        CompoundTag unresolved; String loot="", customName=""; long lootSeed, lastClick=Long.MIN_VALUE/2;
        Data(BlockPos pos,BlockState state) { super(type,pos,state); }
        boolean blocked() { return unresolved!=null || !loot.isEmpty(); }
        void changed() {
            setChanged();
            if(level instanceof ServerLevel) {
                BlockState state=getBlockState();
                level.updateNeighbourForOutputSignal(worldPosition,state.getBlock());
                level.sendBlockUpdated(worldPosition,state,state,Block.UPDATE_ALL);
            }
        }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
        @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveCustomOnly(registries); }
        boolean valid(ItemStack item)
        {
            if(item.isEmpty() || !ItemSizeManager.get(item).getSize(item).isEqualOrSmallerThan(Size.LARGE)
                || item.has(PotteryLegacyComponents.CONTENTS) || item.has(PotteryLegacyComponents.VESSEL)
                || item.has(DataComponents.CONTAINER) || item.has(DataComponents.BUNDLE_CONTENTS)) return false;
            for(ItemStack present:inventory.getItems()) if(!present.isEmpty())
                return ItemStack.isSameItemSameComponents(present,item) || SurvivalFoodStacking.compatible(present,item);
            return true;
        }
        void insert(ItemStack source)
        {
            if(!valid(source)) return;
            for(int i=0;i<36 && !source.isEmpty();i++)
            {
                ItemStack current=inventory.getItem(i);
                if(!current.isEmpty() && !ItemStack.isSameItemSameComponents(current,source)) continue;
                int capacity=current.isEmpty() ? source.getMaxStackSize() : current.getMaxStackSize()-current.getCount();
                if(capacity<=0) continue;
                ItemStack take=source.split(Math.min(capacity,source.getCount()));
                if(current.isEmpty()) inventory.setItem(i,take); else { current.grow(take.getCount()); inventory.setChanged(); }
            }
        }
        Storage<ItemVariant> storage(Direction side)
        {
            if (side != null && !TFCConfig.SERVER.crateEnableAutomation.get()) return null;
            List<SingleStackStorage> slots=new ArrayList<>();
            for(int i=0;i<36;i++)
            {
                final int slot=i;
                slots.add(new SingleStackStorage() {
                    @Override protected ItemStack getStack() { return inventory.getItem(slot); }
                    @Override protected void setStack(ItemStack stack) { inventory.setItem(slot,stack); }
                    @Override protected boolean canInsert(ItemVariant variant) { return !blocked() && side!=Direction.DOWN && valid(variant.toStack()); }
                    @Override protected boolean canExtract(ItemVariant variant) { return !blocked() && (side==null || side==Direction.DOWN); }
                });
            }
            return new CombinedStorage<>(slots);
        }
        @Override protected void loadAdditional(ValueInput input)
        {
            super.loadAdditional(input); NonNullList<ItemStack> items=inventory.getItems(); unresolved=PotterySavedInventory.load(input,"inventory",items);
            loot=input.getStringOr("LootTable",""); lootSeed=input.getLongOr("LootTableSeed",0); customName=input.getStringOr("CustomName","");
        }
        @Override protected void saveAdditional(ValueOutput output)
        {
            super.saveAdditional(output);
            if(unresolved!=null) output.store("inventory",CompoundTag.CODEC,unresolved);
            else { ValueOutput child=output.child("inventory"); child.putInt("Size",36); ContainerHelper.saveAllItems(child,inventory.getItems()); }
            if(!loot.isEmpty()) { output.putString("LootTable",loot); if(lootSeed!=0) output.putLong("LootTableSeed",lootSeed); }
            if(!customName.isEmpty()) output.putString("CustomName",customName);
        }
        @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
        { if(level instanceof ServerLevel && !blocked()) for(ItemStack item:inventory.getItems()) if(!item.isEmpty()) Block.popResource(level,pos,item.copyAndClear()); }
    }
}
