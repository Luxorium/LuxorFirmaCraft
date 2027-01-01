/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

final class CalendarSystemClient
{
    static void register()
    {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            final var connection = client.getConnection();
            final boolean connected = client.player != null && client.level != null && connection != null && connection.getConnection().isConnected();
            CalendarSystem.tickClient(connected ? client.player : null,
                connected && !client.isPaused() && client.level.tickRateManager().runsNormally());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            if (client.getConnection() == null || client.getConnection() == handler) CalendarSystem.resetClient();
        });
    }
    private CalendarSystemClient() {}
}
