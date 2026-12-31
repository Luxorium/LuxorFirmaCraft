/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.dries007.tfc.fabric.CalendarSystem;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.TimeCommand;
import net.minecraft.world.clock.ClockTimeMarker;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(TimeCommand.class)
public abstract class CalendarNativeTimeMixin
{
    @Inject(method = "addTime", at = @At("HEAD"), cancellable = true)
    private static void tfc$addCalendarTime(CommandSourceStack source, Holder<WorldClock> clock, int ticks, CallbackInfoReturnable<Integer> cir)
    {
        if (!CalendarSystem.managesClock(source.getServer()) || !clock.is(WorldClocks.OVERWORLD)) return;
        if (ticks <= 0)
        {
            source.sendFailure(Component.literal("Time must advance by a positive number of ticks."));
            cir.setReturnValue(0);
            return;
        }
        try
        {
            CalendarSystem.skip(source.getServer(), ticks);
            source.sendSuccess(() -> Component.translatableWithFallback("tfc.commands.time.skip_forward", "Skipping forward %s ticks", ticks), true);
            cir.setReturnValue(1);
        }
        catch (ArithmeticException e)
        {
            source.sendFailure(Component.literal("That time exceeds the calendar's range."));
            cir.setReturnValue(0);
        }
    }
}
