/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class BurningLogPileData extends BlockEntity
{
    int logs; long tick=Integer.MIN_VALUE;
    BurningLogPileData(BlockPos pos,BlockState state) { super(LogPiles.burningType,pos,state); }
    static void tick(Level world,BlockPos pos,BlockState state,BurningLogPileData data)
    {
        if(world instanceof ServerLevel server && data.tick>0 && CalendarSystem.playerTicks(server)-data.tick>CharcoalConfig.ticks()) data.finish(server);
    }
    void light(ServerLevel level,int count) { logs=count; tick=CalendarSystem.playerTicks(level); setChanged(); }
    void finish(ServerLevel level)
    {
        BlockState above=level.getBlockState(worldPosition.above());
        if(above.getBlock() instanceof LogPiles.Burning || above.getBlock() instanceof ForgePile) return;
        int charcoal=charcoalAmount(level,logs),height=1; BlockPos cursor=worldPosition.below();
        while(level.getBlockState(cursor).getBlock() instanceof LogPiles.Burning)
        {
            height++; if(level.getBlockEntity(cursor) instanceof BurningLogPileData data) charcoal+=charcoalAmount(level,data.logs);
            cursor=cursor.below();
        }
        BlockPos bottom=worldPosition.below(height-1); BlockState below=level.getBlockState(bottom.below());
        if(below.getBlock() instanceof ForgePile)
        {
            int layers=below.getValue(ForgePile.LAYERS), amount=Math.clamp(charcoal,0,8-layers);
            if(amount>0) { charcoal-=amount; level.setBlockAndUpdate(bottom.below(),below.setValue(ForgePile.LAYERS,layers+amount)); }
        }
        for(int i=0;i<height;i++)
        {
            BlockPos pos=bottom.above(i); int amount=Math.clamp(charcoal,0,8); charcoal-=amount;
            level.setBlockAndUpdate(pos,amount>0 ? LFC.block("charcoal_pile").defaultBlockState().setValue(ForgePile.LAYERS,amount) : Blocks.AIR.defaultBlockState());
        }
    }
    private static int charcoalAmount(ServerLevel level,int logs) { return (int)Math.clamp(logs*(.25f+.25f*level.getRandom().nextFloat()),0,8); }
    @Override protected void loadAdditional(ValueInput in) { super.loadAdditional(in); logs=in.getIntOr("logs",0); tick=in.getLongOr("tick",Integer.MIN_VALUE); }
    @Override protected void saveAdditional(ValueOutput out) { super.saveAdditional(out); out.putInt("logs",logs); out.putLong("tick",tick); }
}
