/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import net.dries007.tfc.fabric.CalendarSystem;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.clock.ClockTimeMarker;
import net.minecraft.world.clock.ClockTimeMarkers;
import net.minecraft.world.clock.ServerClockManager;
import net.minecraft.world.clock.WorldClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerLevel.class)
public abstract class CalendarSleepLevelMixin
{
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/clock/ServerClockManager;moveToTimeMarker(Lnet/minecraft/core/Holder;Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/world/clock/ServerClockManager$MoveResult;"))
    private ServerClockManager.MoveResult tfc$calendarWake(ServerClockManager manager, Holder<WorldClock> clock, ResourceKey<ClockTimeMarker> marker)
    {
        if (marker.equals(ClockTimeMarkers.WAKE_UP_FROM_SLEEP) && CalendarSystem.finishSleep((ServerLevel) (Object) this))
            return ServerClockManager.MoveResult.MOVED;
        return manager.moveToTimeMarker(clock, marker);
    }
}
