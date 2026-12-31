/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

final class HeatConfigClient
{
    static void register()
    {
        ClientPlayNetworking.registerGlobalReceiver(HeatConfig.Sync.TYPE,(packet,context) -> HeatConfig.accept(packet.settings()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client) -> { if(!handler.getConnection().isMemoryConnection()) HeatConfig.reset(); });
    }
    private HeatConfigClient() {}
}
