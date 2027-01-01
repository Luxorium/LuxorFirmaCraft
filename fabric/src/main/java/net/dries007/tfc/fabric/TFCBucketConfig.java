/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.nio.file.Files;
import java.util.Properties;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

final class TFCBucketConfig
{
    record Settings(int woodenCapacity, boolean woodenSources, int metalCapacity, boolean metalSources)
    {
        static final Codec<Settings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, Integer.MAX_VALUE - 2).fieldOf("woodenBucketCapacity").forGetter(Settings::woodenCapacity),
            Codec.BOOL.fieldOf("woodenBucketCanPlaceSources").forGetter(Settings::woodenSources),
            Codec.intRange(0, Integer.MAX_VALUE - 2).fieldOf("metalBucketCapacity").forGetter(Settings::metalCapacity),
            Codec.BOOL.fieldOf("metalBucketCanPlaceSources").forGetter(Settings::metalSources)
        ).apply(i, Settings::new));
    }
    record Sync(Settings settings) implements CustomPacketPayload
    {
        static final Type<Sync> TYPE = new Type<>(LFC.id("bucket_config"));
        static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = ByteBufCodecs.fromCodecWithRegistriesTrusted(Settings.CODEC).map(Sync::new, Sync::settings);
        @Override public Type<Sync> type() { return TYPE; }
    }
    static final Settings DEFAULT = new Settings(1000, false, 1000, false);
    private static volatile Settings current = DEFAULT;
    static Settings get() { return current; }
    static void accept(Settings settings) { current = settings; }
    static void reset() { current = DEFAULT; }
    static void register()
    {
        PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
        ServerLifecycleEvents.SERVER_STARTING.register(server -> load());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> ServerPlayNetworking.send(handler.player, new Sync(current)));
    }
    private static void load()
    {
        final var path = FabricLoader.getInstance().getConfigDir().resolve("tfc-buckets.properties");
        final Properties p = new Properties();
        try
        {
            Files.createDirectories(path.getParent());
            if (Files.notExists(path)) Files.writeString(path, "# Capacity in mB. Restart the server after editing.\nwoodenBucketCapacity=1000\nwoodenBucketCanPlaceSources=false\nmetalBucketCapacity=1000\nmetalBucketCanPlaceSources=false\n", java.nio.file.StandardOpenOption.CREATE_NEW);
            try (var reader = Files.newBufferedReader(path)) { p.load(reader); }
        }
        catch (java.io.IOException e) { org.slf4j.LoggerFactory.getLogger("tfc-buckets").warn("Cannot read {}", path, e); }
        current = fromConfig();
    }
    static Settings fromConfig()
    {
        var config = net.dries007.tfc.fabric.config.TFCConfig.SERVER;
        return new Settings(config.woodenBucketCapacity.get(), config.woodenBucketCanPlaceSources.get(), config.metalBucketCapacity.get(), config.metalBucketCanPlaceSources.get());
    }
    private static int capacity(Properties p, String key) { try { int n = Integer.parseInt(p.getProperty(key, "1000").trim()); return n >= 0 && n < Integer.MAX_VALUE - 1 ? n : 1000; } catch (NumberFormatException e) { return 1000; } }
    private static boolean bool(Properties p, String key) { return Boolean.parseBoolean(p.getProperty(key, "false")); }
    private TFCBucketConfig() {}
}
