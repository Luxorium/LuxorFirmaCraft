/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.sounds.BlockSoundSets;

final class FireJackLantern extends CarvedPumpkinBlock implements EntityBlock
{
    private static Block block;
    static void register()
    {
        block=LFC.block("jack_o_lantern",FireJackLantern::new);
        BerryTickCounter.support(block);
    }
    private FireJackLantern(Properties p) { super(p.strength(1).sound(BlockSoundSets.WOOD).randomTicks().lightLevel(s->15)); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new BerryTickCounter(pos,state); }
    @Override public void setPlacedBy(net.minecraft.world.level.Level level,BlockPos pos,BlockState state,net.minecraft.world.entity.LivingEntity entity,net.minecraft.world.item.ItemStack stack)
    {
        super.setPlacedBy(level,pos,state,entity,stack);
        if(level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof BerryTickCounter counter) counter.reset(server);
    }
    static boolean light(ServerLevel level,BlockPos pos)
    {
        BlockState old=level.getBlockState(pos);
        if(old.is(Blocks.CARVED_PUMPKIN))
        {
            if(!level.setBlockAndUpdate(pos,block.defaultBlockState().setValue(FACING,old.getValue(FACING)))) return false;
        }
        else if(!old.is(block)) return false;
        if(level.getBlockEntity(pos) instanceof BerryTickCounter counter) counter.reset(level);
        return true;
    }
    static boolean extinguish(ServerLevel level,BlockPos pos,BlockState state)
    { return state.is(block) && level.setBlockAndUpdate(pos,Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(FACING,state.getValue(FACING))); }
    @Override protected void randomTick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random)
    {
        int duration=FiremakingConfig.jackOLanternTicks();
        if(duration>0 && level.getBlockEntity(pos) instanceof BerryTickCounter counter && CalendarSystem.playerTicks(level)-counter.lastTick()>duration)
            level.setBlockAndUpdate(pos,Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(FACING,state.getValue(FACING)));
    }
}
