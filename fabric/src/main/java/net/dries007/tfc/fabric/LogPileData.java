/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class LogPileData extends BlockEntity
{
    final NonNullList<ItemStack> items=NonNullList.withSize(16,ItemStack.EMPTY);
    List<CompoundTag> unresolved=List.of();
    long lastClick=Long.MIN_VALUE/2;
    boolean placement=true, converting;
    LogPileData(BlockPos pos,BlockState state) { super(LogPiles.pileType,pos,state); }
    int count() { int n=0; for(ItemStack item:items) if(!item.isEmpty()) n++; return n; }
    boolean ready() { return unresolved.isEmpty(); }
    boolean canBurn() { return ready() && items.stream().allMatch(item -> item.isEmpty() || item.getCount()==1); }
    boolean insert(ItemStack stack,boolean all)
    {
        if(!ready() || stack.isEmpty()) return false;
        boolean changed=false;
        for(int i=0;i<16 && !stack.isEmpty();i++) if(items.get(i).isEmpty())
        { items.set(i,stack.split(1)); changed=true; if(!all) break; }
        if(changed) refresh(); return changed;
    }
    void refresh()
    {
        setChanged();
        if(!(level instanceof ServerLevel server) || !ready()) return;
        if(ready() && count()<16 && level.getBlockEntity(worldPosition.above()) instanceof LogPileData above && above.ready())
        {
            for(int i=0;i<16 && count()<16;i++)
                if(!above.items.get(i).isEmpty()) for(int j=0;j<16;j++) if(items.get(j).isEmpty()) { items.set(j,above.items.get(i).split(1)); break; }
            above.refresh();
        }
        int n=count();
        if(n==0 && ready()) server.setBlockAndUpdate(worldPosition,Blocks.AIR.defaultBlockState());
        else if(server.getBlockState(worldPosition).getBlock() instanceof LogPiles.Pile)
            server.setBlockAndUpdate(worldPosition,server.getBlockState(worldPosition).setValue(LogPiles.COUNT,Math.max(1,Math.min(16,n))));
    }
    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in); items.clear(); unresolved=FirepitInventory.load(in,items);
        if(ready()) for(int i=0;i<16;i++) while(items.get(i).getCount()>1)
        {
            int empty=-1; for(int j=0;j<16;j++) if(items.get(j).isEmpty()) { empty=j; break; }
            if(empty<0) break;
            items.set(empty,items.get(i).split(1));
        }
        lastClick=in.getLongOr("tick",Long.MIN_VALUE/2); placement=in.getBooleanOr("placement",true);
    }
    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out); ContainerHelper.saveAllItems(out,items); FirepitInventory.save(out,unresolved);
        out.putLong("tick",lastClick); out.putBoolean("placement",placement);
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state)
    {
        super.preRemoveSideEffects(pos,state);
        if(!(level instanceof ServerLevel server) || converting) return;
        if(!ready())
        {
            ItemStack recovery=new ItemStack(LogPiles.recovery);
            recovery.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(LogPiles.pileType,saveCustomOnly(server.registryAccess())));
            Block.popResource(server,pos,recovery); return;
        }
        for(ItemStack item:items) if(!item.isEmpty()) Block.popResource(server,pos,item.copyAndClear());
    }
}
