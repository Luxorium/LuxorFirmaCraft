/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;

/** A logical-thread clock for Fabric's level-free ingredient test API. */
final class IngredientClock
{
    record Reading(long ticks, List<Float> decaySettings) {}
    private static volatile MinecraftServer server;
    private static volatile Supplier<Reading> client = () -> null;
    static void register()
    {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> server = s);
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> { if (server == s) server = null; });
    }
    static void client(Supplier<Reading> supplier) { client = supplier; }
    static Reading now()
    {
        var running = server;
        if (running != null && running.isSameThread()) return new Reading(CalendarSystem.playerTicks(running.overworld()), FoodDecayConfig.current());
        return client.get();
    }
    private IngredientClock() {}
}
