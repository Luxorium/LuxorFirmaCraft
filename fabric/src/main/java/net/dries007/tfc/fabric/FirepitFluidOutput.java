/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;

/** Plan fluid output on detached stacks, with strict and partial-transfer modes. */
final class FirepitFluidOutput
{
    static boolean fill(ItemStack[] slots, boolean[] reserved, String fluidId, int millibuckets, float temperature, ServerLevel level)
    {
        return fill(slots,reserved,fluidId,millibuckets,temperature,level,true);
    }
    /** Transfer the available portion and discard any fluid that does not fit. */
    static boolean fillPartial(ItemStack[] slots, boolean[] reserved, String fluidId, int millibuckets, float temperature, ServerLevel level)
    {
        return fill(slots,reserved,fluidId,millibuckets,temperature,level,false);
    }
    private static boolean fill(ItemStack[] slots, boolean[] reserved, String fluidId, int millibuckets, float temperature, ServerLevel level, boolean requireAll)
    {
        if (millibuckets < 0) return false;
        if (millibuckets == 0) return true;
        Identifier id=Identifier.tryParse(fluidId);
        var fluid=id==null ? null : BuiltInRegistries.FLUID.getOptional(id).orElse(null);
        if(fluid==null || fluid==Fluids.EMPTY) return false;
        ItemStack[] work = new ItemStack[slots.length];
        for(int i=0;i<slots.length;i++) work[i]=slots[i].copy();
        long remaining=(long)millibuckets*(FluidConstants.BUCKET/1000);
        for(int i=0;i<work.length && remaining>0;i++)
        {
            if(reserved[i] || work[i].isEmpty()) continue;
            // Existing casting semantics preserve hot metal alloys and legacy molds.
            String metal=MetalAlloy.fluidKey(id);
            if(Metals.exists(metal))
            {
                int unit=(int)(FluidConstants.BUCKET/1000);
                int low=0,high=(int)Math.min(Integer.MAX_VALUE,remaining/unit);
                while(low<high)
                {
                    int middle=low+(int)(((long)high-low+1)/2);
                    if(Casting.fill(work[i],metal,middle,(int)temperature,level).isEmpty()) high=middle-1;
                    else low=middle;
                }
                if(low>0)
                {
                    work[i]=Casting.fill(work[i],metal,low,(int)temperature,level);
                    remaining-=(long)low*unit;
                }
            }
            if(remaining==0) break;
            SimpleContainer scratch=new SimpleContainer(1);
            scratch.setItem(0,work[i]);
            var context=ContainerItemContext.ofSingleSlot(ContainerStorage.of(scratch,null).getSlot(0));
            var storage=context.find(FluidStorage.ITEM);
            if(storage==null) continue;
            long inserted;
            try(Transaction tx=Transaction.openOuter())
            {
                inserted=storage.insert(FluidVariant.of(fluid),remaining,tx);
                if(inserted<=0) continue;
                tx.commit();
            }
            ItemStack updated=scratch.getItem(0);
            HeatComponent heat=updated.get(HeatComponent.TYPE);
            Metals.Heat definition=Metals.heat(updated);
            float capacity=heat!=null ? heat.capacity(updated) : definition==null ? 0 : definition.capacity();
            float incoming=net.dries007.tfc.fabric.util.data.FluidHeat.getOrUnknown(id)
                .heatCapacity((float)inserted/(FluidConstants.BUCKET/1000));
            if(capacity>0 && Float.isFinite(capacity) && incoming>0 && Float.isFinite(incoming))
            {
                float previous=heat==null ? 0 : heat.temperature(updated,CalendarSystem.playerTicks(level));
                float total=capacity+incoming;
                HeatComponent.setTemperature(updated,level,previous*capacity/total+temperature*incoming/total);
            }
            work[i]=updated;
            remaining-=inserted;
        }
        if(requireAll && remaining!=0) return false;
        System.arraycopy(work,0,slots,0,slots.length);
        return true;
    }
    private FirepitFluidOutput() {}
}
