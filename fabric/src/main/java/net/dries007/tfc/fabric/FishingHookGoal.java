/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;

/** Original fish attraction to small or large bait within twelve blocks. */
final class FishingHookGoal extends MoveToBlockGoal
{
    private static final TagKey<EntityType<?>> LARGE=TagKey.create(Registries.ENTITY_TYPE,LFC.id("needs_large_fishing_bait"));
    private static final TagKey<Fluid> WATER=TagKey.create(Registries.FLUID,LFC.id("any_infinite_water"));
    private PortFishingHook hook;
    FishingHookGoal(PathfinderMob mob) { super(mob,.9,16); }
    @Override public void tick()
    {
        if (isReachedTarget() && hook!=null && hook.getHookedIn()==null)
        {
            hook.hook(mob);
            mob.level().playSound(null,mob.blockPosition(),SoundEvents.FISHING_BOBBER_SPLASH,SoundSource.NEUTRAL,
                1f+mob.getRandom().nextFloat(),1f+mob.getRandom().nextFloat());
            if (mob.getType().builtInRegistryHolder().is(LARGE) || mob.getRandom().nextInt(12)==0) hook.eatBait();
        }
        super.tick();
    }
    @Override public boolean canContinueToUse()
    { return hook!=null && !hook.isRemoved() && hook.getPlayerOwner()!=null && hook.getHookedIn()==null && super.canContinueToUse(); }
    @Override protected boolean isValidTarget(LevelReader level,BlockPos pos) { return level.getFluidState(pos).is(WATER); }
    @Override protected BlockPos getMoveToTarget() { return blockPos; }
    @Override protected boolean findNearestBlock()
    {
        boolean large=mob.getType().builtInRegistryHolder().is(LARGE);
        for (PortFishingHook candidate : mob.level().getEntitiesOfClass(PortFishingHook.class,new AABB(mob.blockPosition()).inflate(12),
            h -> !h.isRemoved() && h.getPlayerOwner()!=null && h.getHookedIn()==null))
        {
            int type=FishingBait.type(candidate.bait());
            if (type==(large?2:1)) { hook=candidate; blockPos=hook.blockPosition(); return true; }
        }
        return false;
    }
}
