/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

final class ClimateNetworkClient
{
    static void register()
    {
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> WeatherClientClimate.clearClientCache());
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> request());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> WeatherView.reset());
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> {
            WeatherView.reset();
            if (level != null && client.getConnection() != null) request();
        });
    }
    private static void request()
    {
        if (ClientPlayNetworking.canSend(ClimateModels.Request.TYPE)) ClientPlayNetworking.send(new ClimateModels.Request());
    }
    private ClimateNetworkClient() {}
}
