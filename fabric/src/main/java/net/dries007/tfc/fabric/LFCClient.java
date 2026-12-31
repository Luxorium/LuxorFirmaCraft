/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.dries007.tfc.fabric.network.DataManagerSyncPacket;
import net.dries007.tfc.fabric.util.data.DataManagers;

public final class LFCClient implements ClientModInitializer
{
    @Override
    public void onInitializeClient()
    {
        ClientPlayNetworking.registerGlobalReceiver(DataManagerSyncPacket.TYPE, (packet, context) -> {
            if (context.player().connection.getConnection().isMemoryConnection()) return;
            packet.handle(false);
            DataManagers.refresh();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            if (!handler.getConnection().isMemoryConnection()) DataManagers.clear();
        });
        KnappingClient.register();
        OreProspectingClient.register();
        PotteryClient.register();
        SurvivalClient.register();
        MetalClient.register();
        CastingClient.register();
        FirepitClient.register();
        FieldGuideClient.register();
    }
}
