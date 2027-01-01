/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.dries007.tfc.fabric.config.TFCConfig;

final class ConfigSyncClient
{
    private static final Object LOCK = new Object();
    private static final Set<Object> CLOSED = Collections.newSetFromMap(new WeakHashMap<>());

    static void register()
    {
        TFCConfig.loadClient(FabricLoader.getInstance().getConfigDir());
        ClientPlayNetworking.registerGlobalReceiver(ConfigSync.Sync.TYPE, (packet, context) -> {
            var connection = context.player().connection;
            context.client().execute(() -> receive(context.client().getConnection(), connection, connection.getConnection().isConnected(), packet.json()));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> disconnect(client.getConnection(), handler));
    }
    static void receive(Object current, Object source, boolean connected, String json)
    {
        synchronized (LOCK) {
            if (current != null && current == source && connected && !CLOSED.contains(source)) ConfigSync.accept(json);
        }
    }
    static void disconnect(Object current, Object disconnected)
    {
        synchronized (LOCK) {
            CLOSED.add(disconnected);
            if (current == null || current == disconnected) TFCConfig.resetClientServer();
        }
    }
    private ConfigSyncClient() {}
}
