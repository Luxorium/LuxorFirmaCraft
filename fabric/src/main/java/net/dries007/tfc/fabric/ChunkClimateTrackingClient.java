/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;

final class ChunkClimateTrackingClient
{
    static void register()
    {
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> WeatherClientClimate.watchClientChunk(chunk));
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> WeatherClientClimate.invalidateClientChunk(chunk));
    }

    private ChunkClimateTrackingClient() {}
}
