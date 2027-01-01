/* Adapted from TFC's TFCAvoidEntityGoal, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.Predicate;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.player.Player;

/** Runs from the nearest creature, unless that one stands still or sneaks on dry land, or has this animal on the hook. */
class WaryGoal<T extends LivingEntity> extends AvoidEntityGoal<T>
{
    static WaryGoal<Player> players(PathfinderMob mob) { return new WaryGoal<>(mob, Player.class, 8, 5, 5.4, e -> true); }

    WaryGoal(PathfinderMob mob, Class<T> type, float distance, double far, double near, Predicate<LivingEntity> avoided) { super(mob, type, distance, far, near, avoided::test); }

    @Override public boolean canUse()
    {
        return super.canUse() && !((toAvoid.isSteppingCarefully() || toAvoid.getDeltaMovement().length() < .01) && !toAvoid.isInWater()) && !hooked();
    }

    @Override public boolean canContinueToUse() { return super.canContinueToUse() && !hooked(); }

    private boolean hooked() { return toAvoid instanceof Player player && player.fishing instanceof PortFishingHook hook && hook.getHookedIn() == mob; }
}
