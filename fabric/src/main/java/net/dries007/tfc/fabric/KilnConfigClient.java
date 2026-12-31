/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
final class KilnConfigClient
{
    static void register()
    {
        ClientPlayNetworking.registerGlobalReceiver(KilnConfig.Sync.TYPE,(packet,context)->KilnConfig.accept(packet.settings()));
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client)->{if(!handler.getConnection().isMemoryConnection()) KilnConfig.reset();});
    }
    private KilnConfigClient() {}
}
