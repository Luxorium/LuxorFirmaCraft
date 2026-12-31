/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.LevelReader;

final class LobsterTrapGoal extends MoveToBlockGoal
{
    private static final TagKey<EntityType<?>> CATCHABLE=TagKey.create(Registries.ENTITY_TYPE,LFC.id("caught_in_lobster_traps"));
    LobsterTrapGoal(PathfinderMob mob) { super(mob,1,16); }
    @Override public boolean canUse() { return mob.getType().builtInRegistryHolder().is(CATCHABLE) && super.canUse(); }
    @Override public void tick()
    {
        super.tick();
        if (isReachedTarget() && mob.level() instanceof ServerLevel level && level.getBlockEntity(blockPos) instanceof LobsterTrapData trap && trap.canCatch())
        {
            level.playSound(null,blockPos,SoundEvents.IRON_DOOR_CLOSE,SoundSource.BLOCKS,1,1);
            trap.catchEntity(level,mob);
        }
    }
    @Override protected boolean findNearestBlock()
    {
        if (!(mob.level() instanceof ServerLevel level)) return false;
        var found=level.getPoiManager().findClosest(type->type==LobsterTrap.BAITED_POI,mob.blockPosition(),16,PoiManager.Occupancy.ANY);
        if (found.isEmpty()) return false; blockPos=found.get(); return true;
    }
    @Override protected boolean isValidTarget(LevelReader level,BlockPos pos)
    { var state=level.getBlockState(pos); return state.getBlock() instanceof LobsterTrap && state.getValue(LobsterTrap.TRAP)==LobsterTrap.TrapState.BAITED; }
    @Override protected BlockPos getMoveToTarget() { return blockPos; }
    @Override public double acceptedDistance() { return 1.8; }
}
