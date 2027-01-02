/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Deliver device heat to the heat consumers implemented by the port. */
final class DeviceHeat
{
    static void provide(ServerLevel level,BlockPos pos,float temperature)
    {
        if(!Float.isFinite(temperature) || temperature<0 || !level.isLoaded(pos)) return;
        Crucible.heat(level,pos,temperature);
        if(!(level.getBlockEntity(pos) instanceof MoldTable.Data table) || !table.unresolved.isEmpty() || table.pendingFlow!=null) return;
        ItemStack item=table.items.getFirst(); if(item.isEmpty()) return;
        Casting.Charge charge=item.get(Casting.METAL); HeatComponent heat=item.get(HeatComponent.TYPE);
        if(charge==null && heat==null && Metals.heat(item)==null) return;
        boolean changed=false;
        if(charge!=null && charge.temperature(level,level.getGameTime(),false)!=temperature)
        { item.set(Casting.METAL,Casting.Charge.at(level, charge.alloy(),temperature,level.getGameTime())); changed=true; }
        if(heat!=null && heat.temperature(item,CalendarSystem.playerTicks(level))!=temperature || heat==null && charge==null)
        { HeatComponent.setTemperature(item,level,temperature); changed=true; }
        if(changed) table.changed();
    }
    private DeviceHeat() {}
}
