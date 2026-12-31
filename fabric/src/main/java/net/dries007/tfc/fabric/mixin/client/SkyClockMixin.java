/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric.mixin.client;

import net.dries007.tfc.fabric.SkyClient;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

@Mixin(net.minecraft.world.timeline.AttributeTrackSampler.class)
abstract class SkyClockMixin
{
    @Shadow @Final private net.minecraft.world.clock.ClockManager clockManager;
    @Shadow @Final private net.minecraft.core.Holder<net.minecraft.world.clock.WorldClock> clock;
    @Unique private boolean lfc$daily;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void lfc$rememberPeriod(CallbackInfo ci, @Local(argsOnly = true) java.util.Optional<Integer> period) { lfc$daily = period.isPresent() && period.get() == 24_000; }

    @WrapOperation(method = "applyTimeBased", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/clock/ClockInstance;totalTicks()J"))
    private long lfc$solarTime(net.minecraft.world.clock.ClockInstance instance, Operation<Long> original)
    {
        final long ticks = original.call(instance);
        return lfc$daily && clockManager instanceof net.minecraft.client.ClientClockManager ? SkyClient.dayTime(clock, ticks) : ticks;
    }
}
