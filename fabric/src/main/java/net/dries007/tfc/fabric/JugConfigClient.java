/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

final class JugConfigClient
{
    static void register()
    {
        ClientPlayNetworking.registerGlobalReceiver(JugConfig.Sync.TYPE, (packet, context) -> JugConfig.accept(packet.settings()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            if (!handler.getConnection().isMemoryConnection()) JugConfig.reset();
        });
    }
    private JugConfigClient() {}
}
