/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.TimeCommand;
import net.minecraft.world.clock.ClockTimeMarker;
import net.minecraft.world.clock.WorldClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(TimeCommand.class)
public interface CalendarTimeAccessor
{
    @Invoker("setTimeToTimeMarker")
    static int tfc$setTimeMarker(CommandSourceStack source, Holder<WorldClock> clock, ResourceKey<ClockTimeMarker> marker) throws CommandSyntaxException
    {
        throw new AssertionError();
    }
}
