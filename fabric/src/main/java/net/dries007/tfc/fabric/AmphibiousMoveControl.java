/* Adapted from TFC TrueAmphibiousMoveControl, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.BooleanSupplier;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;

/** Swims smoothly in water and walks normally on land. */
final class AmphibiousMoveControl extends SmoothSwimmingMoveControl<PathfinderMob>
{
    private final MoveControl<PathfinderMob> walking;
    private final PathfinderMob animal;
    private final BooleanSupplier frozen;

    AmphibiousMoveControl(PathfinderMob mob, BooleanSupplier frozen)
    {
        super(mob, 85, 10, .1f, .5f, false); walking = new MoveControl<>(mob); animal = mob; this.frozen = frozen;
    }
    @Override public void setWantedPosition(double x, double y, double z, double speed) { super.setWantedPosition(x, y, z, speed); walking.setWantedPosition(x, y, z, speed); }
    @Override public void strafe(float forward, float sideways) { super.strafe(forward, sideways); walking.strafe(forward, sideways); }
    @Override public void tick()
    {
        if (frozen.getAsBoolean()) return;
        if (animal.isInWater()) super.tick(); else walking.tick();
    }
}
