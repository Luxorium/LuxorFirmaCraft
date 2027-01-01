/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Map;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.dries007.tfc.fabric.config.TFCConfig;

final class ConfigSync
{
    private static final Gson GSON = new Gson();
    private static final int MAX_SYNC_CHARS = 262144;
    record Sync(String json) implements CustomPacketPayload
    {
        static final Type<Sync> TYPE = new Type<>(LFC.id("shared_config"));
        static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(MAX_SYNC_CHARS), Sync::json, Sync::new);
        @Override public Type<Sync> type() { return TYPE; }
    }
    static void register()
    {
        TFCConfig.loadCommon(FabricLoader.getInstance().getConfigDir());
        PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> TFCConfig.loadServer(FabricLoader.getInstance().getConfigDir(), server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> resetServer());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (ServerPlayNetworking.canSend(handler.player, Sync.TYPE)) {
                String json = GSON.toJson(TFCConfig.serverSnapshot());
                if (json.length() <= MAX_SYNC_CHARS) ServerPlayNetworking.send(handler.player, new Sync(json));
                else LFC.LOGGER.warn("Server config snapshot is too large to synchronize");
            }
        });
    }
    static void resetServer()
    {
        TFCConfig.resetServer();
        net.dries007.tfc.fabric.config.SurvivalConfig.reset();
        HeatConfig.reset(); TFCBucketConfig.reset(); JugConfig.reset(); KilnConfig.reset();
        BlastConfig.reset(); CharcoalConfig.reset(); ComposterConfig.reset(); FireboxConfig.reset(); NestConfig.reset();
        PowderKegConfig.reset(); ThatchBedConfig.reset(); WeatherSnowConfig.reset(); StoneConfig.reset();
        FoodDecayConfig.reset(); FiremakingConfig.reset(); Candles.reset();
    }
    static void accept(String json)
    {
        try {
            Map<String, String> data = GSON.fromJson(json, new TypeToken<Map<String, String>>() {}.getType());
            if (data == null || data.values().stream().anyMatch(value -> value == null)) throw new IllegalArgumentException("Invalid config snapshot");
            TFCConfig.acceptServerSnapshot(data);
        } catch (RuntimeException e) {
            TFCConfig.resetClientServer();
            LFC.LOGGER.warn("Invalid server config snapshot", e);
        }
    }
    private ConfigSync() {}
}
